package com.urbanlens.complaint.service;

import com.urbanlens.category.entity.Category;
import com.urbanlens.category.repository.CategoryJpaRepository;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintDetailResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintSummaryResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.CreateComplaintRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.CreateDraftRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.StatusHistoryEntryResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.SubmissionResult;
import com.urbanlens.complaint.dto.ComplaintDtos.UpdateDraftRequest;
import com.urbanlens.complaint.entity.Complaint;
import com.urbanlens.complaint.entity.ComplaintSource;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.complaint.entity.ComplaintStatusHistory;
import com.urbanlens.complaint.port.ComplaintAnalysisHook;
import com.urbanlens.complaint.port.ComplaintEvidencePort;
import com.urbanlens.complaint.port.ComplaintLocationResolver;
import com.urbanlens.complaint.port.ComplaintLocationResolver.LocationResolution;
import com.urbanlens.complaint.port.ComplaintRoutingHook;
import com.urbanlens.complaint.repository.ComplaintJpaRepository;
import com.urbanlens.complaint.repository.ComplaintStatusHistoryJpaRepository;
import com.urbanlens.location.entity.LocationSource;
import com.urbanlens.municipality.repository.MunicipalAreaJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ComplaintService {
    private static final String IDEMPOTENCY_CONSTRAINT = "uq_complaints_citizen_idempotency";
    private static final Sort LIST_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ComplaintJpaRepository complaints;
    private final ComplaintStatusHistoryJpaRepository statusHistory;
    private final MunicipalityJpaRepository municipalities;
    private final MunicipalAreaJpaRepository wards;
    private final CategoryJpaRepository categories;
    private final UserAccountJpaRepository users;
    private final ComplaintLocationResolver locationResolver;
    private final ComplaintRoutingHook routingHook;
    private final ComplaintAnalysisHook analysisHook;
    private final ComplaintEvidencePort evidencePort;
    private final Clock clock;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readNewTx;

    public ComplaintService(
            ComplaintJpaRepository complaints,
            ComplaintStatusHistoryJpaRepository statusHistory,
            MunicipalityJpaRepository municipalities,
            MunicipalAreaJpaRepository wards,
            CategoryJpaRepository categories,
            UserAccountJpaRepository users,
            ComplaintLocationResolver locationResolver,
            ComplaintRoutingHook routingHook,
            ComplaintAnalysisHook analysisHook,
            ComplaintEvidencePort evidencePort,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.complaints = complaints;
        this.statusHistory = statusHistory;
        this.municipalities = municipalities;
        this.wards = wards;
        this.categories = categories;
        this.users = users;
        this.locationResolver = locationResolver;
        this.routingHook = routingHook;
        this.analysisHook = analysisHook;
        this.evidencePort = evidencePort;
        this.clock = clock;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.readNewTx = new TransactionTemplate(transactionManager);
        this.readNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readNewTx.setReadOnly(true);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional
    public ComplaintDetailResponse createDraft(AuthPrincipal actor, CreateDraftRequest request) {
        String title = normalizeOptionalText(request.title(), "title");
        String description = normalizeOptionalText(request.description(), "description");
        String address = normalizeOptionalText(request.address(), "address");
        LocationResolution location = resolveOptionalLocation(
                actor.municipalityId(), request.latitude(), request.longitude());
        Category category = resolveOptionalActiveCategory(actor.municipalityId(), request.categoryId());

        var draft = Complaint.newDraft(
                municipalities.getReferenceById(actor.municipalityId()),
                users.getReferenceById(actor.userId()),
                category,
                title,
                description,
                address,
                ComplaintSource.MANUAL);
        if (location != null && location.wardId() != null) {
            draft.setMunicipalArea(wards.getReferenceById(location.wardId()));
        }
        draft = complaints.saveAndFlush(draft);

        if (request.latitude() != null && request.longitude() != null) {
            boolean outOfArea = location != null && !location.withinMunicipality();
            LocationSource source = request.locationSource() == null
                    ? LocationSource.MANUAL_PIN : request.locationSource();
            complaints.updateDraftLocation(draft.getId(), actor.userId(), actor.municipalityId(),
                    request.latitude(), request.longitude(), location == null ? null : location.wardId(),
                    request.locationAccuracyMeters(), source.name(), outOfArea, outOfArea);
            draft = complaints.findByIdAndCitizenIdAndMunicipalityId(
                    draft.getId(), actor.userId(), actor.municipalityId())
                    .orElseThrow(ComplaintService::notFound);
        }

        statusHistory.saveAndFlush(new ComplaintStatusHistory(
                draft, 0L, null, ComplaintStatus.DRAFT,
                users.getReferenceById(actor.userId()), "draft_created"));

        return toDetailResponse(draft);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional
    public ComplaintDetailResponse updateDraft(AuthPrincipal actor, UUID draftId, UpdateDraftRequest request) {
        Complaint draft = complaints.findOwnedForUpdate(draftId, actor.userId(), actor.municipalityId())
                .orElseThrow(ComplaintService::notFound);
        if (draft.getStatus() != ComplaintStatus.DRAFT) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_COMPLAINT_STATE);
        }

        Category category = request.categoryId() == null
                ? draft.getCategory()
                : resolveRequiredActiveCategory(actor.municipalityId(), request.categoryId());
        String title = request.title() == null
                ? draft.getTitle()
                : requireNonBlank(request.title(), "title");
        String description = request.description() == null
                ? draft.getDescription()
                : requireNonBlank(request.description(), "description");
        String address = request.address() == null
                ? draft.getAddress()
                : normalizeBlankToNull(request.address());

        boolean updateLocation = request.latitude() != null || request.longitude() != null;
        LocationResolution location = null;
        if (updateLocation) {
            location = resolveRequiredLocation(actor.municipalityId(), request.latitude(), request.longitude());
        }

        draft.updateDraft(category, title, description, address);
        draft = complaints.saveAndFlush(draft);

        if (updateLocation) {
            boolean outOfArea = !location.withinMunicipality();
            LocationSource source = request.locationSource() == null
                    ? (draft.getLocationSource() == null ? LocationSource.MANUAL_PIN : draft.getLocationSource())
                    : request.locationSource();
            Double accuracy = request.locationAccuracyMeters() == null
                    ? draft.getLocationAccuracyMeters() : request.locationAccuracyMeters();
            complaints.updateDraftLocation(draft.getId(), actor.userId(), actor.municipalityId(),
                    request.latitude(), request.longitude(), location.wardId(),
                    accuracy, source.name(), outOfArea, outOfArea);
            draft = complaints.findByIdAndCitizenIdAndMunicipalityId(
                    draft.getId(), actor.userId(), actor.municipalityId())
                    .orElseThrow(ComplaintService::notFound);
        }
        return toDetailResponse(draft);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    public SubmissionResult submitDraft(AuthPrincipal actor, UUID draftId, UUID idempotencyKey) {
        if (idempotencyKey == null) {
            throw validationFailed("idempotencyKey", "NotNull");
        }
        SubmissionResult result;
        try {
            result = Objects.requireNonNull(writeTx.execute(status ->
                    submitDraftInTransaction(actor, draftId, idempotencyKey)));
        } catch (DataIntegrityViolationException exception) {
            if (!isIdempotencyViolation(exception)) {
                throw exception;
            }
            Complaint existing = Objects.requireNonNull(readNewTx.execute(status ->
                    complaints.findByCitizenIdAndIdempotencyKey(actor.userId(), idempotencyKey).orElse(null)));
            // A different draft cannot legitimately share the same idempotency key.
            if (!existing.getId().equals(draftId)) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_CONFLICT);
            }
            byte[] expected = ComplaintFingerprint.forDraftSubmission(
                    draftId, actor.municipalityId(),
                    existing.getCategory().getId(), existing.getTitle(), existing.getDescription(),
                    existing.getLatitude(), existing.getLongitude(), existing.getAddress());
            if (!Arrays.equals(existing.getRequestFingerprint(), expected)) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return new SubmissionResult(readNewTx.execute(s -> toDetailResponse(existing)), false);
        }

        if (result.created()) {
            invokePostSubmissionHooks(result.complaint());
        }
        return result;
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    public SubmissionResult submitComplaint(AuthPrincipal actor, CreateComplaintRequest request,
            UUID resolvedIdempotencyKey) {
        if (resolvedIdempotencyKey == null) {
            throw validationFailed("idempotencyKey", "NotNull");
        }
        String title = requireNonBlank(request.title(), "title");
        String description = requireNonBlank(request.description(), "description");
        String address = normalizeBlankToNull(request.address());
        ComplaintSource source = request.source() == null ? ComplaintSource.MANUAL : request.source();
        byte[] fingerprint = ComplaintFingerprint.forDirectSubmission(
                actor.municipalityId(), request.categoryId(), title, description,
                request.latitude(), request.longitude(), address, source);

        LocationSource locationSource = request.locationSource() == null
                ? LocationSource.MANUAL_PIN : request.locationSource();
        SubmissionResult result;
        try {
            result = Objects.requireNonNull(writeTx.execute(status -> submitComplaintInTransaction(
                    actor, request.categoryId(), title, description,
                    request.latitude(), request.longitude(), request.locationAccuracyMeters(), locationSource,
                    address, source, resolvedIdempotencyKey, fingerprint)));
        } catch (DataIntegrityViolationException exception) {
            if (!isIdempotencyViolation(exception)) {
                throw exception;
            }
            return Objects.requireNonNull(readNewTx.execute(status ->
                    resolveIdempotentReplay(actor.userId(), resolvedIdempotencyKey, fingerprint)));
        }

        if (result.created()) {
            invokePostSubmissionHooks(result.complaint());
        }
        return result;
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<ComplaintSummaryResponse> listMyComplaints(AuthPrincipal actor, ComplaintStatus status,
            UUID categoryId, int page, int size) {
        var pageable = PageRequest.of(page, size, LIST_SORT);
        Page<Complaint> result;
        if (status != null && categoryId != null) {
            result = complaints.findByCitizenIdAndMunicipalityIdAndStatusAndCategoryId(
                    actor.userId(), actor.municipalityId(), status, categoryId, pageable);
        } else if (status != null) {
            result = complaints.findByCitizenIdAndMunicipalityIdAndStatus(
                    actor.userId(), actor.municipalityId(), status, pageable);
        } else if (categoryId != null) {
            result = complaints.findByCitizenIdAndMunicipalityIdAndCategoryId(
                    actor.userId(), actor.municipalityId(), categoryId, pageable);
        } else {
            result = complaints.findByCitizenIdAndMunicipalityId(
                    actor.userId(), actor.municipalityId(), pageable);
        }
        return PageResponse.of(result.map(ComplaintService::toSummaryResponse));
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public ComplaintDetailResponse getMyComplaint(AuthPrincipal actor, UUID complaintId) {
        Complaint complaint = complaints.findByIdAndCitizenIdAndMunicipalityId(
                        complaintId, actor.userId(), actor.municipalityId())
                .orElseThrow(ComplaintService::notFound);
        return toDetailResponse(complaint);
    }

    private SubmissionResult submitDraftInTransaction(AuthPrincipal actor, UUID draftId, UUID idempotencyKey) {
        Complaint draft = complaints.findOwnedForUpdate(draftId, actor.userId(), actor.municipalityId())
                .orElseThrow(ComplaintService::notFound);

        if (draft.getStatus() != ComplaintStatus.DRAFT) {
            if (draft.getStatus() == ComplaintStatus.SUBMITTED
                    && idempotencyKey.equals(draft.getIdempotencyKey())) {
                return new SubmissionResult(toDetailResponse(draft), false);
            }
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_COMPLAINT_STATE);
        }

        validateDraftCompleteness(draft);
        Category category = resolveRequiredActiveCategory(actor.municipalityId(), draft.getCategory().getId());
        LocationResolution location = resolveRequiredLocation(
                actor.municipalityId(), draft.getLatitude(), draft.getLongitude());

        byte[] fingerprint = ComplaintFingerprint.forDraftSubmission(
                draft.getId(), actor.municipalityId(), category.getId(),
                draft.getTitle(), draft.getDescription(),
                draft.getLatitude(), draft.getLongitude(), draft.getAddress());

        var existingWithKey = complaints.findByCitizenIdAndIdempotencyKey(actor.userId(), idempotencyKey);
        if (existingWithKey.isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_CONFLICT);
        }

        String referenceNumber = generateReferenceNumber();
        Instant submittedAt = clock.instant();
        long nextSeq = statusHistory.findMaxSequenceNoByComplaintId(draft.getId()) + 1;

        boolean outOfArea = !location.withinMunicipality();
        int updated = complaints.markDraftSubmitted(
                draft.getId(), actor.userId(), actor.municipalityId(),
                referenceNumber, location.wardId(), draft.getLatitude(), draft.getLongitude(),
                outOfArea, outOfArea, idempotencyKey, fingerprint, submittedAt);
        if (updated != 1) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_COMPLAINT_STATE);
        }

        Complaint submitted = complaints.findByIdAndCitizenIdAndMunicipalityId(
                        draft.getId(), actor.userId(), actor.municipalityId())
                .orElseThrow(ComplaintService::notFound);

        statusHistory.saveAndFlush(new ComplaintStatusHistory(
                submitted, nextSeq, ComplaintStatus.DRAFT, ComplaintStatus.SUBMITTED,
                users.getReferenceById(actor.userId()), "citizen_submitted"));

        return new SubmissionResult(toDetailResponse(submitted), true);
    }

    private SubmissionResult submitComplaintInTransaction(AuthPrincipal actor, UUID categoryId, String title,
            String description, double latitude, double longitude, Double accuracyMeters,
            LocationSource locationSource, String address, ComplaintSource source,
            UUID idempotencyKey, byte[] fingerprint) {
        var existing = complaints.findByCitizenIdAndIdempotencyKey(actor.userId(), idempotencyKey);
        if (existing.isPresent()) {
            return matchExistingOrConflict(existing.get(), fingerprint);
        }

        Category category = resolveRequiredActiveCategory(actor.municipalityId(), categoryId);
        LocationResolution location = resolveRequiredLocation(actor.municipalityId(), latitude, longitude);
        boolean outOfArea = !location.withinMunicipality();

        String referenceNumber = generateReferenceNumber();
        Instant submittedAt = clock.instant();

        UUID complaintId = complaints.insertSubmitted(
                referenceNumber, actor.municipalityId(), actor.userId(), category.getId(),
                location.wardId(), title, description, latitude, longitude,
                accuracyMeters, locationSource.name(), outOfArea, outOfArea, address,
                source.name(), idempotencyKey, fingerprint, submittedAt);

        Complaint saved = complaints.findByIdAndCitizenIdAndMunicipalityId(
                        complaintId, actor.userId(), actor.municipalityId())
                .orElseThrow(() -> new IllegalStateException("Submitted complaint could not be reloaded"));

        statusHistory.saveAndFlush(new ComplaintStatusHistory(
                saved, 0L, null, ComplaintStatus.SUBMITTED,
                users.getReferenceById(actor.userId()), "citizen_submitted"));

        return new SubmissionResult(toDetailResponse(saved), true);
    }

    private SubmissionResult resolveIdempotentReplay(UUID citizenId, UUID idempotencyKey, byte[] fingerprint) {
        Complaint existing = complaints.findByCitizenIdAndIdempotencyKey(citizenId, idempotencyKey)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_CONFLICT));
        return matchExistingOrConflict(existing, fingerprint);
    }

    private SubmissionResult matchExistingOrConflict(Complaint existing, byte[] fingerprint) {
        if (!Arrays.equals(existing.getRequestFingerprint(), fingerprint)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_CONFLICT);
        }
        return new SubmissionResult(toDetailResponse(existing), false);
    }

    private void invokePostSubmissionHooks(ComplaintDetailResponse complaint) {
        routingHook.onComplaintSubmitted(complaint.municipalityId(), complaint.id(), complaint.categoryId());
        analysisHook.onComplaintSubmitted(complaint.id(), complaint.municipalityId(), complaint.categoryId());
    }

    private void validateDraftCompleteness(Complaint draft) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (draft.getCategory() == null) {
            issues.add(new ValidationIssue("categoryId", "NotNull"));
        }
        if (draft.getTitle() == null || draft.getTitle().isBlank()) {
            issues.add(new ValidationIssue("title", "NotBlank"));
        }
        if (draft.getDescription() == null || draft.getDescription().isBlank()) {
            issues.add(new ValidationIssue("description", "NotBlank"));
        }
        if (draft.getLatitude() == null) {
            issues.add(new ValidationIssue("latitude", "NotNull"));
        }
        if (draft.getLongitude() == null) {
            issues.add(new ValidationIssue("longitude", "NotNull"));
        }
        if (!issues.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED, issues);
        }
    }

    private Category resolveOptionalActiveCategory(UUID municipalityId, UUID categoryId) {
        return categoryId == null ? null : resolveRequiredActiveCategory(municipalityId, categoryId);
    }

    private Category resolveRequiredActiveCategory(UUID municipalityId, UUID categoryId) {
        Category category = categories.findByIdAndMunicipalityId(categoryId, municipalityId)
                .orElseThrow(ComplaintService::notFound);
        if (!category.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
        }
        return category;
    }

    private LocationResolution resolveOptionalLocation(UUID municipalityId, Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return null;
        }
        return resolveRequiredLocation(municipalityId, latitude, longitude);
    }

    private LocationResolution resolveRequiredLocation(UUID municipalityId, Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            throw validationFailed(latitude == null ? "latitude" : "longitude", "NotNull");
        }
        if (!Double.isFinite(latitude) || latitude < -90.0 || latitude > 90.0) {
            throw validationFailed("latitude", "Range");
        }
        if (!Double.isFinite(longitude) || longitude < -180.0 || longitude > 180.0) {
            throw validationFailed("longitude", "Range");
        }
        LocationResolution resolution;
        try {
            resolution = locationResolver.resolve(municipalityId, latitude, longitude);
        } catch (DataAccessException invalid) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
        }
        return resolution;
    }

    private String generateReferenceNumber() {
        long seq = complaints.nextReferenceSequence();
        int year = Year.now(clock).getValue();
        return String.format("UL-%d-%06d", year, seq);
    }

    private ComplaintDetailResponse toDetailResponse(Complaint complaint) {
        List<StatusHistoryEntryResponse> history = statusHistory
                .findByComplaintIdOrderBySequenceNoAsc(complaint.getId())
                .stream()
                .map(entry -> new StatusHistoryEntryResponse(
                        entry.getId(),
                        entry.getSequenceNo(),
                        entry.getOldStatus(),
                        entry.getNewStatus(),
                        entry.getChangedBy() == null ? null : entry.getChangedBy().getId(),
                        entry.getReasonCode(),
                        entry.getCreatedAt()))
                .toList();
        List<UUID> imageIds = evidencePort.findAttachedImageIds(complaint.getId());
        var category = complaint.getCategory();
        var ward = complaint.getMunicipalArea();
        return new ComplaintDetailResponse(
                complaint.getId(),
                complaint.getReferenceNumber(),
                complaint.getMunicipality().getId(),
                complaint.getCitizen().getId(),
                category == null ? null : category.getId(),
                category == null ? null : category.getCode(),
                category == null ? null : category.getName(),
                ward == null ? null : ward.getId(),
                ward == null ? null : ward.getCode(),
                ward == null ? null : ward.getName(),
                complaint.getIncidentId(),
                complaint.getTitle(),
                complaint.getDescription(),
                complaint.getLatitude(),
                complaint.getLongitude(),
                complaint.getLocationAccuracyMeters(),
                complaint.getLocationSource(),
                complaint.isOutOfArea(),
                complaint.isNeedsLocationReview(),
                complaint.getAddress(),
                complaint.getSource(),
                complaint.getStatus(),
                complaint.getPriority(),
                complaint.getIdempotencyKey(),
                imageIds,
                history,
                complaint.getSubmittedAt(),
                complaint.getVersion(),
                complaint.getCreatedAt(),
                complaint.getUpdatedAt());
    }

    private static ComplaintSummaryResponse toSummaryResponse(Complaint complaint) {
        var category = complaint.getCategory();
        var ward = complaint.getMunicipalArea();
        return new ComplaintSummaryResponse(
                complaint.getId(),
                complaint.getReferenceNumber(),
                complaint.getMunicipality().getId(),
                complaint.getCitizen().getId(),
                category == null ? null : category.getId(),
                category == null ? null : category.getCode(),
                category == null ? null : category.getName(),
                ward == null ? null : ward.getId(),
                ward == null ? null : ward.getCode(),
                ward == null ? null : ward.getName(),
                complaint.getIncidentId(),
                complaint.getTitle(),
                complaint.getLatitude(),
                complaint.getLongitude(),
                complaint.getLocationAccuracyMeters(),
                complaint.getLocationSource(),
                complaint.isOutOfArea(),
                complaint.isNeedsLocationReview(),
                complaint.getAddress(),
                complaint.getSource(),
                complaint.getStatus(),
                complaint.getPriority(),
                complaint.getSubmittedAt(),
                complaint.getVersion(),
                complaint.getCreatedAt(),
                complaint.getUpdatedAt());
    }

    private static boolean isIdempotencyViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String constraint = violation.getConstraintName();
                if (constraint != null && (constraint.equals(IDEMPOTENCY_CONSTRAINT)
                        || constraint.endsWith("." + IDEMPOTENCY_CONSTRAINT))) {
                    return true;
                }
            }
            cause = cause.getCause();
        }
        return false;
    }

    private static String normalizeOptionalText(String raw, String field) {
        if (raw == null) {
            return null;
        }
        return requireNonBlank(raw, field);
    }

    private static String normalizeBlankToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static String requireNonBlank(String raw, String field) {
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            throw validationFailed(field, "NotBlank");
        }
        return stripped;
    }

    private static ApiException validationFailed(String field, String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                List.of(new ValidationIssue(field, code)));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
    }
}
