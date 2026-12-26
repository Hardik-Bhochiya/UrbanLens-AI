package com.urbanlens;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.complaint.entity.Complaint;
import com.urbanlens.complaint.entity.ComplaintSource;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.complaint.repository.ComplaintJpaRepository;
import com.urbanlens.evidence.config.StorageProperties;
import com.urbanlens.evidence.entity.ComplaintImage;
import com.urbanlens.evidence.entity.EvidenceCheck;
import com.urbanlens.evidence.entity.EvidenceOutcome;
import com.urbanlens.evidence.entity.EvidenceReasonCode;
import com.urbanlens.evidence.entity.ImageState;
import com.urbanlens.evidence.repository.ComplaintImageRepository;
import com.urbanlens.evidence.repository.EvidenceCheckRepository;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.evidence.service.ImageValidationService;
import com.urbanlens.evidence.service.ImageValidationService.ExifMetadata;
import com.urbanlens.evidence.service.ImageValidationService.ValidatedImage;
import com.urbanlens.evidence.storage.StorageException;
import com.urbanlens.evidence.storage.StorageService;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.Role;
import com.urbanlens.user.entity.UserAccount;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvidenceServiceTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_MUNICIPALITY_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID CITIZEN_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID OTHER_CITIZEN_ID = UUID.fromString("22222222-2222-2222-2222-888888888888");
    private static final UUID OFFICER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID SESSION_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID COMPLAINT_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID IMAGE_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    @Mock private ComplaintJpaRepository complaints;
    @Mock private ComplaintImageRepository images;
    @Mock private EvidenceCheckRepository checks;
    @Mock private UserAccountJpaRepository users;
    @Mock private ImageValidationService validator;
    @Mock private StorageService storage;
    @Mock private AuditService audit;

    private EvidenceService service;
    private Municipality municipality;
    private UserAccount citizen;
    private Complaint complaint;
    private AuthPrincipal citizenActor;

    @BeforeEach
    void setUp() throws Exception {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        lenient().when(txManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());
        var props = new StorageProperties("local", "", "", "", "urbanlens-evidence", "./target/test-evidence",
                5_000_000L, 6000, 6000, 200, 200, 5, Duration.ofMinutes(5), Duration.ofDays(7), 2000.0);
        service = new EvidenceService(complaints, images, checks, users, validator, storage, props, audit,
                Clock.fixed(NOW, ZoneOffset.UTC), txManager);

        municipality = instantiate(Municipality.class);
        setField(municipality, "id", MUNICIPALITY_ID);
        citizen = new UserAccount("citizen@example.test", "Citizen", "hash", "active");
        setField(citizen, "id", CITIZEN_ID);
        complaint = Complaint.newDraft(municipality, citizen, null, "Water leak", "Desc", null,
                ComplaintSource.MANUAL);
        setField(complaint, "id", COMPLAINT_ID);
        setField(complaint, "status", ComplaintStatus.SUBMITTED);
        setField(complaint, "latitude", 18.96);
        setField(complaint, "longitude", 72.85);
        citizenActor = new AuthPrincipal(CITIZEN_ID, MUNICIPALITY_ID, SESSION_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void uploadRecordsFlagsWithoutRejectingMissingExifAndDetectsDuplicatesAndMismatches() throws Exception {
        var file = new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});
        var validated = new ValidatedImage(
                new byte[] {1, 2, 3},
                "complaints/" + COMPLAINT_ID + "/obj.png",
                "photo.png",
                "image/png",
                3L,
                new byte[32],
                100, // below min 200 -> LOW_IMAGE_QUALITY
                100,
                new ExifMetadata(true, NOW.minus(Duration.ofDays(30)), 19.50, 72.85)); // old + far away

        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(complaint));
        when(images.countByComplaintIdAndStateNot(COMPLAINT_ID, ImageState.PURGED)).thenReturn(0L);
        when(validator.validate(COMPLAINT_ID, file)).thenReturn(validated);
        when(storage.bucket()).thenReturn("urbanlens-evidence");
        when(users.getReferenceById(CITIZEN_ID)).thenReturn(citizen);
        when(images.existsBySha256HashAndState(any(), eq(ImageState.AVAILABLE))).thenReturn(true);
        when(images.saveAndFlush(any(ComplaintImage.class))).thenAnswer(inv -> {
            ComplaintImage img = inv.getArgument(0);
            setField(img, "id", IMAGE_ID);
            return img;
        });

        var response = service.uploadImage(citizenActor, COMPLAINT_ID, file);

        assertThat(response.id()).isEqualTo(IMAGE_ID);
        assertThat(response.state()).isEqualTo(ImageState.AVAILABLE);

        var captor = ArgumentCaptor.forClass(List.class);
        verify(checks).saveAllAndFlush(captor.capture());
        List<EvidenceCheck> savedChecks = captor.getValue();
        assertThat(savedChecks).extracting(EvidenceCheck::getReasonCode)
                .contains(EvidenceReasonCode.TIMESTAMP_MISMATCH,
                        EvidenceReasonCode.LOCATION_MISMATCH,
                        EvidenceReasonCode.DUPLICATE_IMAGE,
                        EvidenceReasonCode.LOW_IMAGE_QUALITY);
    }

    @Test
    void compensatesObjectStorageWhenDatabasePersistenceFails() {
        var file = new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});
        var validated = new ValidatedImage(
                new byte[] {1, 2, 3},
                "complaints/" + COMPLAINT_ID + "/orphan-test.png",
                "photo.png", "image/png", 3L, new byte[32], 300, 300,
                new ExifMetadata(false, null, null, null));

        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(complaint));
        when(images.countByComplaintIdAndStateNot(COMPLAINT_ID, ImageState.PURGED)).thenReturn(0L);
        when(validator.validate(COMPLAINT_ID, file)).thenReturn(validated);
        when(storage.bucket()).thenReturn("urbanlens-evidence");
        when(users.getReferenceById(CITIZEN_ID)).thenReturn(citizen);
        when(images.saveAndFlush(any(ComplaintImage.class))).thenThrow(new RuntimeException("DB write failed"));

        assertThatThrownBy(() -> service.uploadImage(citizenActor, COMPLAINT_ID, file))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("DB write failed");

        verify(storage).deleteObject("complaints/" + COMPLAINT_ID + "/orphan-test.png");
    }

    @Test
    void storageFailureReturns502AndNeverPersistsMetadata() {
        var file = new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});
        var validated = new ValidatedImage(
                new byte[] {1, 2, 3},
                "complaints/" + COMPLAINT_ID + "/fail.png",
                "photo.png", "image/png", 3L, new byte[32], 300, 300,
                new ExifMetadata(false, null, null, null));

        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(complaint));
        when(images.countByComplaintIdAndStateNot(COMPLAINT_ID, ImageState.PURGED)).thenReturn(0L);
        when(validator.validate(COMPLAINT_ID, file)).thenReturn(validated);
        doThrow(new StorageException("MinIO down")).when(storage).putObject(any(), any(), any());

        assertThatThrownBy(() -> service.uploadImage(citizenActor, COMPLAINT_ID, file))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.STORAGE_ERROR);
                });
        verify(images, never()).saveAndFlush(any());
    }

    @Test
    void enforcesAccessUrlAuthorizationForCitizenOfficerCmoAndOtherCity() throws Exception {
        ComplaintImage image = sampleImage();
        when(images.findWithComplaintByIdAndState(IMAGE_ID, ImageState.AVAILABLE)).thenReturn(Optional.of(image));
        when(storage.generatePresignedGetUrl(eq(image.getObjectKey()), any(Duration.class)))
                .thenReturn("https://minio.local/presigned");

        // Owner citizen allowed
        var ownerUrl = service.generateAccessUrl(citizenActor, authFor(citizenActor, Role.CITIZEN), IMAGE_ID);
        assertThat(ownerUrl.url()).isEqualTo("https://minio.local/presigned");

        // Officer in same municipality allowed
        var officerActor = new AuthPrincipal(OFFICER_ID, MUNICIPALITY_ID, SESSION_ID);
        assertThat(service.generateAccessUrl(officerActor, authFor(officerActor, Role.OFFICER), IMAGE_ID).url())
                .isEqualTo("https://minio.local/presigned");

        // CMO in same municipality allowed
        assertThat(service.generateAccessUrl(officerActor, authFor(officerActor, Role.CMO), IMAGE_ID).url())
                .isEqualTo("https://minio.local/presigned");

        // Another citizen denied (404)
        var otherCitizen = new AuthPrincipal(OTHER_CITIZEN_ID, MUNICIPALITY_ID, SESSION_ID);
        assertThatThrownBy(() -> service.generateAccessUrl(otherCitizen, authFor(otherCitizen, Role.CITIZEN), IMAGE_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.NOT_FOUND));

        // Officer from another municipality denied (404)
        var outsiderOfficer = new AuthPrincipal(OFFICER_ID, OTHER_MUNICIPALITY_ID, SESSION_ID);
        assertThatThrownBy(() -> service.generateAccessUrl(
                outsiderOfficer, authFor(outsiderOfficer, Role.OFFICER), IMAGE_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void restrictsDeletionByComplaintLifecycleAndAuditsPurge() throws Exception {
        ComplaintImage image = sampleImage();
        when(images.findWithComplaintByIdAndState(IMAGE_ID, ImageState.AVAILABLE)).thenReturn(Optional.of(image));

        // Allowed while SUBMITTED
        service.deleteImage(citizenActor, authFor(citizenActor, Role.CITIZEN), IMAGE_ID);
        assertThat(image.getState()).isEqualTo(ImageState.PURGED);
        verify(storage).deleteObject(image.getObjectKey());
        verify(audit).record(MUNICIPALITY_ID, CITIZEN_ID, "complaint_image.deleted", "complaint_image", IMAGE_ID);

        // Blocked once UNDER_REVIEW
        ComplaintImage lockedImage = sampleImage();
        setField(lockedImage.getComplaint(), "status", ComplaintStatus.UNDER_REVIEW);
        when(images.findWithComplaintByIdAndState(IMAGE_ID, ImageState.AVAILABLE)).thenReturn(Optional.of(lockedImage));

        assertThatThrownBy(() -> service.deleteImage(citizenActor, authFor(citizenActor, Role.CITIZEN), IMAGE_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.INVALID_COMPLAINT_STATE);
                });
    }

    @Test
    void cleansUpPendingOrphanImages() throws Exception {
        ComplaintImage orphan = sampleImage();
        setField(orphan, "state", ImageState.PENDING);
        when(images.findByStateAndCreatedAtBefore(eq(ImageState.PENDING), any(Instant.class)))
                .thenReturn(List.of(orphan));
        when(storage.objectExists(orphan.getObjectKey())).thenReturn(true);

        int cleaned = service.cleanupPendingOrphans(Duration.ofHours(1));
        assertThat(cleaned).isEqualTo(1);
        assertThat(orphan.getState()).isEqualTo(ImageState.PURGED);
        verify(storage).deleteObject(orphan.getObjectKey());
    }

    private ComplaintImage sampleImage() throws Exception {
        var img = new ComplaintImage(complaint, citizen, "urbanlens-evidence",
                "complaints/" + COMPLAINT_ID + "/sample.png",
                "sample.png", "image/png", 1024L, new byte[32], 320, 240,
                false, null, null, null, ImageState.AVAILABLE);
        setField(img, "id", IMAGE_ID);
        return img;
    }

    private static UsernamePasswordAuthenticationToken authFor(AuthPrincipal actor, Role role) {
        return UsernamePasswordAuthenticationToken.authenticated(actor, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }

    private static <T> T instantiate(Class<T> type) throws Exception {
        var ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static <T> T eq(T value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }
}
