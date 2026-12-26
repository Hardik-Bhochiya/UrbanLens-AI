package com.urbanlens.evidence.service;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.complaint.entity.Complaint;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.complaint.repository.ComplaintJpaRepository;
import com.urbanlens.evidence.config.StorageProperties;
import com.urbanlens.evidence.dto.EvidenceDtos.ComplaintImageResponse;
import com.urbanlens.evidence.dto.EvidenceDtos.EvidenceCheckResponse;
import com.urbanlens.evidence.dto.EvidenceDtos.ImageAccessUrlResponse;
import com.urbanlens.evidence.entity.ComplaintImage;
import com.urbanlens.evidence.entity.EvidenceCheck;
import com.urbanlens.evidence.entity.EvidenceOutcome;
import com.urbanlens.evidence.entity.EvidenceReasonCode;
import com.urbanlens.evidence.entity.ImageState;
import com.urbanlens.evidence.repository.ComplaintImageRepository;
import com.urbanlens.evidence.repository.EvidenceCheckRepository;
import com.urbanlens.evidence.service.ImageValidationService.ValidatedImage;
import com.urbanlens.evidence.storage.StorageException;
import com.urbanlens.evidence.storage.StorageService;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.Role;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class EvidenceService {
    private static final Logger log = LoggerFactory.getLogger(EvidenceService.class);
    private static final Set<ComplaintStatus> UPLOAD_ALLOWED_STATES =
            EnumSet.of(ComplaintStatus.DRAFT, ComplaintStatus.SUBMITTED, ComplaintStatus.UNDER_REVIEW);
    private static final Set<ComplaintStatus> DELETE_ALLOWED_STATES =
            EnumSet.of(ComplaintStatus.DRAFT, ComplaintStatus.SUBMITTED);
    private static final Duration FUTURE_CLOCK_TOLERANCE = Duration.ofHours(1);
    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private final ComplaintJpaRepository complaints;
    private final ComplaintImageRepository images;
    private final EvidenceCheckRepository checks;
    private final UserAccountJpaRepository users;
    private final ImageValidationService validator;
    private final StorageService storage;
    private final StorageProperties properties;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate writeTx;

    public EvidenceService(
            ComplaintJpaRepository complaints,
            ComplaintImageRepository images,
            EvidenceCheckRepository checks,
            UserAccountJpaRepository users,
            ImageValidationService validator,
            StorageService storage,
            StorageProperties properties,
            AuditService audit,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.complaints = complaints;
        this.images = images;
        this.checks = checks;
        this.users = users;
        this.validator = validator;
        this.storage = storage;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    public ComplaintImageResponse uploadImage(AuthPrincipal actor, UUID complaintId, MultipartFile file) {
        Complaint complaint = complaints.findByIdAndCitizenIdAndMunicipalityId(
                        complaintId, actor.userId(), actor.municipalityId())
                .orElseThrow(EvidenceService::notFound);

        if (!UPLOAD_ALLOWED_STATES.contains(complaint.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_COMPLAINT_STATE);
        }
        long existingCount = images.countByComplaintIdAndStateNot(complaint.getId(), ImageState.PURGED);
        if (existingCount >= properties.maxImagesPerComplaint()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }

        ValidatedImage validated = validator.validate(complaint.getId(), file);

        try {
            storage.putObject(validated.objectKey(), validated.content(), validated.mediaType());
        } catch (StorageException ex) {
            log.atError().addKeyValue("complaintId", complaint.getId())
                    .log("Failed to store complaint image in object storage");
            throw new ApiException(HttpStatus.BAD_GATEWAY, ErrorCode.STORAGE_ERROR);
        }

        try {
            return Objects.requireNonNull(writeTx.execute(status -> persistImageAndChecks(
                    actor, complaintId, validated)));
        } catch (RuntimeException dbFailure) {
            compensateStorageDelete(validated.objectKey(), complaintId);
            throw dbFailure;
        }
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public List<ComplaintImageResponse> listComplaintImages(AuthPrincipal actor, Authentication auth,
            UUID complaintId) {
        Complaint complaint = findAuthorizedComplaint(actor, auth, complaintId);
        List<ComplaintImage> list = images.findByComplaintIdAndStateOrderByCreatedAtAscIdAsc(
                complaint.getId(), ImageState.AVAILABLE);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<EvidenceCheck>> checksByImage = checks
                .findByImageIdInOrderByCreatedAtAscIdAsc(list.stream().map(ComplaintImage::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(c -> c.getImage().getId()));
        return list.stream()
                .map(image -> toResponse(image, checksByImage.getOrDefault(image.getId(), List.of())))
                .toList();
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public ImageAccessUrlResponse generateAccessUrl(AuthPrincipal actor, Authentication auth, UUID imageId) {
        ComplaintImage image = images.findWithComplaintByIdAndState(imageId, ImageState.AVAILABLE)
                .orElseThrow(EvidenceService::notFound);
        enforceReadAuthorization(actor, auth, image.getComplaint());

        Duration ttl = properties.presignedUrlTtl();
        String url;
        try {
            url = storage.generatePresignedGetUrl(image.getObjectKey(), ttl);
        } catch (StorageException ex) {
            log.atError().addKeyValue("imageId", imageId).log("Failed to generate presigned image URL");
            throw new ApiException(HttpStatus.BAD_GATEWAY, ErrorCode.STORAGE_ERROR);
        }
        return new ImageAccessUrlResponse(image.getId(), url, clock.instant().plus(ttl), image.getMediaType());
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional
    public void deleteImage(AuthPrincipal actor, Authentication auth, UUID imageId) {
        ComplaintImage image = images.findWithComplaintByIdAndState(imageId, ImageState.AVAILABLE)
                .orElseThrow(EvidenceService::notFound);
        Complaint complaint = image.getComplaint();
        if (!complaint.getMunicipality().getId().equals(actor.municipalityId())) {
            throw notFound();
        }
        boolean isOwner = complaint.getCitizen().getId().equals(actor.userId());
        boolean isAdmin = hasRole(auth, Role.ADMIN);
        if (!isOwner && !isAdmin) {
            throw notFound();
        }
        if (!DELETE_ALLOWED_STATES.contains(complaint.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_COMPLAINT_STATE);
        }

        try {
            storage.deleteObject(image.getObjectKey());
        } catch (StorageException ex) {
            log.atError().addKeyValue("imageId", imageId).log("Failed to delete image object from storage");
            throw new ApiException(HttpStatus.BAD_GATEWAY, ErrorCode.STORAGE_ERROR);
        }

        image.markPurged();
        images.saveAndFlush(image);
        audit.record(actor.municipalityId(), actor.userId(), "complaint_image.deleted",
                "complaint_image", image.getId());
    }

    @Transactional
    public int cleanupPendingOrphans(Duration olderThan) {
        Instant cutoff = clock.instant().minus(olderThan);
        List<ComplaintImage> orphans = images.findByStateAndCreatedAtBefore(ImageState.PENDING, cutoff);
        int cleaned = 0;
        for (ComplaintImage orphan : orphans) {
            try {
                if (storage.objectExists(orphan.getObjectKey())) {
                    storage.deleteObject(orphan.getObjectKey());
                }
                orphan.markPurged();
                images.saveAndFlush(orphan);
                cleaned++;
            } catch (StorageException ex) {
                log.atWarn().addKeyValue("imageId", orphan.getId())
                        .log("Orphan image cleanup failed; will retry later");
            }
        }
        return cleaned;
    }

    private ComplaintImageResponse persistImageAndChecks(AuthPrincipal actor, UUID complaintId,
            ValidatedImage validated) {
        Complaint complaint = complaints.findByIdAndCitizenIdAndMunicipalityId(
                        complaintId, actor.userId(), actor.municipalityId())
                .orElseThrow(EvidenceService::notFound);

        boolean duplicateExists = images.existsBySha256HashAndState(validated.sha256Hash(), ImageState.AVAILABLE);

        ComplaintImage entity = new ComplaintImage(
                complaint,
                users.getReferenceById(actor.userId()),
                storage.bucket(),
                validated.objectKey(),
                validated.originalFilename(),
                validated.mediaType(),
                validated.byteSize(),
                validated.sha256Hash(),
                validated.widthPx(),
                validated.heightPx(),
                validated.exif().present(),
                validated.exif().capturedAt(),
                validated.exif().latitude(),
                validated.exif().longitude(),
                ImageState.AVAILABLE);
        entity = images.saveAndFlush(entity);

        List<EvidenceCheck> createdChecks = buildEvidenceChecks(complaint, entity, validated, duplicateExists);
        checks.saveAllAndFlush(createdChecks);

        return toResponse(entity, createdChecks);
    }

    private List<EvidenceCheck> buildEvidenceChecks(Complaint complaint, ComplaintImage image,
            ValidatedImage validated, boolean duplicateExists) {
        List<EvidenceCheck> result = new ArrayList<>();
        var exif = validated.exif();
        Instant now = clock.instant();

        // 1. EXIF presence (advisory only — missing EXIF must never reject a complaint)
        if (!exif.present()) {
            result.add(check(complaint, image, "EXIF_METADATA", EvidenceOutcome.INCONCLUSIVE,
                    EvidenceReasonCode.MISSING_EXIF, "No EXIF metadata present in uploaded image"));
        } else {
            result.add(check(complaint, image, "EXIF_METADATA", EvidenceOutcome.PASS,
                    null, "EXIF metadata present"));
        }

        // 2. EXIF capture timestamp plausibility
        if (exif.capturedAt() == null) {
            result.add(check(complaint, image, "EXIF_TIMESTAMP", EvidenceOutcome.INCONCLUSIVE,
                    EvidenceReasonCode.MISSING_EXIF, "No capture timestamp found in EXIF"));
        } else if (exif.capturedAt().isBefore(now.minus(properties.exifMaxAge()))
                || exif.capturedAt().isAfter(now.plus(FUTURE_CLOCK_TOLERANCE))) {
            result.add(check(complaint, image, "EXIF_TIMESTAMP", EvidenceOutcome.FLAGGED,
                    EvidenceReasonCode.TIMESTAMP_MISMATCH,
                    "Image capture timestamp differs significantly from submission time"));
        } else {
            result.add(check(complaint, image, "EXIF_TIMESTAMP", EvidenceOutcome.PASS,
                    null, "Capture timestamp is within expected window"));
        }

        // 3. EXIF GPS proximity to reported complaint location
        if (exif.latitude() == null || exif.longitude() == null
                || complaint.getLatitude() == null || complaint.getLongitude() == null) {
            result.add(check(complaint, image, "EXIF_LOCATION", EvidenceOutcome.INCONCLUSIVE,
                    EvidenceReasonCode.MISSING_EXIF, "GPS coordinates unavailable for comparison"));
        } else {
            double distanceMeters = haversineMeters(
                    exif.latitude(), exif.longitude(), complaint.getLatitude(), complaint.getLongitude());
            if (distanceMeters > properties.exifMaxDistanceMeters()) {
                result.add(check(complaint, image, "EXIF_LOCATION", EvidenceOutcome.FLAGGED,
                        EvidenceReasonCode.LOCATION_MISMATCH,
                        "EXIF GPS is " + Math.round(distanceMeters) + "m from reported location"));
            } else {
                result.add(check(complaint, image, "EXIF_LOCATION", EvidenceOutcome.PASS,
                        null, "EXIF GPS matches reported location within tolerance"));
            }
        }

        // 4. Duplicate image SHA-256 check
        if (duplicateExists) {
            result.add(check(complaint, image, "IMAGE_DUPLICATE", EvidenceOutcome.FLAGGED,
                    EvidenceReasonCode.DUPLICATE_IMAGE, "Identical image content was previously uploaded"));
        } else {
            result.add(check(complaint, image, "IMAGE_DUPLICATE", EvidenceOutcome.PASS,
                    null, "No identical previous upload found"));
        }

        // 5. Image resolution/quality check
        if (validated.widthPx() < properties.minWidthPx() || validated.heightPx() < properties.minHeightPx()) {
            result.add(check(complaint, image, "IMAGE_QUALITY", EvidenceOutcome.FLAGGED,
                    EvidenceReasonCode.LOW_IMAGE_QUALITY,
                    "Image resolution " + validated.widthPx() + "x" + validated.heightPx() + " is below recommended minimum"));
        } else {
            result.add(check(complaint, image, "IMAGE_QUALITY", EvidenceOutcome.PASS,
                    null, "Image resolution meets recommended minimum"));
        }

        return result;
    }

    private Complaint findAuthorizedComplaint(AuthPrincipal actor, Authentication auth, UUID complaintId) {
        if (hasAnyStaffRole(auth)) {
            Complaint complaint = complaints.findById(complaintId).orElseThrow(EvidenceService::notFound);
            if (!complaint.getMunicipality().getId().equals(actor.municipalityId())) {
                throw notFound();
            }
            return complaint;
        }
        return complaints.findByIdAndCitizenIdAndMunicipalityId(
                        complaintId, actor.userId(), actor.municipalityId())
                .orElseThrow(EvidenceService::notFound);
    }

    private void enforceReadAuthorization(AuthPrincipal actor, Authentication auth, Complaint complaint) {
        if (!complaint.getMunicipality().getId().equals(actor.municipalityId())) {
            throw notFound();
        }
        if (hasAnyStaffRole(auth)) {
            return;
        }
        if (!complaint.getCitizen().getId().equals(actor.userId())) {
            throw notFound();
        }
    }

    private void compensateStorageDelete(String objectKey, UUID complaintId) {
        try {
            storage.deleteObject(objectKey);
        } catch (RuntimeException cleanupError) {
            log.atError()
                    .addKeyValue("complaintId", complaintId)
                    .addKeyValue("objectKey", objectKey)
                    .log("Compensating delete failed after database persistence error");
        }
    }

    private static EvidenceCheck check(Complaint complaint, ComplaintImage image, String type,
            EvidenceOutcome outcome, EvidenceReasonCode reason, String details) {
        return new EvidenceCheck(complaint, image, UUID.randomUUID(), type, outcome, reason, details);
    }

    private static ComplaintImageResponse toResponse(ComplaintImage image, List<EvidenceCheck> checkEntities) {
        List<EvidenceCheckResponse> checkDtos = checkEntities.stream()
                .map(c -> new EvidenceCheckResponse(
                        c.getId(), c.getCheckType(), c.getOutcome(), c.getReasonCode(), c.getDetails(),
                        c.getCreatedAt()))
                .toList();
        return new ComplaintImageResponse(
                image.getId(),
                image.getComplaint().getId(),
                image.getUploadedBy().getId(),
                image.getOriginalFilename(),
                image.getObjectKey(),
                image.getMediaType(),
                image.getByteSize(),
                HexFormat.of().formatHex(image.getSha256Hash()),
                image.getWidthPx(),
                image.getHeightPx(),
                image.isExifPresent(),
                image.getExifCapturedAt(),
                image.getExifLatitude(),
                image.getExifLongitude(),
                image.getState(),
                checkDtos,
                image.getCreatedAt(),
                image.getUpdatedAt());
    }

    private static boolean hasAnyStaffRole(Authentication auth) {
        return hasRole(auth, Role.OFFICER) || hasRole(auth, Role.CMO) || hasRole(auth, Role.ADMIN);
    }

    private static boolean hasRole(Authentication auth, Role role) {
        if (auth == null) {
            return false;
        }
        String authority = "ROLE_" + role.name();
        Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
        return authorities != null && authorities.stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_METERS * c;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
    }
}
