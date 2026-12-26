package com.urbanlens;

import com.urbanlens.category.entity.Category;
import com.urbanlens.category.repository.CategoryJpaRepository;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.complaint.dto.ComplaintDtos.CreateComplaintRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.SubmissionResult;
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
import com.urbanlens.complaint.service.ComplaintFingerprint;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.municipality.entity.MunicipalArea;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.municipality.repository.MunicipalAreaJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.entity.UserAccount;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.lang.reflect.Field;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComplaintServiceTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CITIZEN_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID OTHER_CITIZEN_ID = UUID.fromString("22222222-2222-2222-2222-999999999999");
    private static final UUID SESSION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID CATEGORY_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID WARD_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID COMPLAINT_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final UUID IDEMPOTENCY_KEY = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T05:30:00Z");
    private static final AuthPrincipal ACTOR = new AuthPrincipal(CITIZEN_ID, MUNICIPALITY_ID, SESSION_ID);

    @Mock private ComplaintJpaRepository complaints;
    @Mock private ComplaintStatusHistoryJpaRepository statusHistory;
    @Mock private MunicipalityJpaRepository municipalities;
    @Mock private MunicipalAreaJpaRepository wards;
    @Mock private CategoryJpaRepository categories;
    @Mock private UserAccountJpaRepository users;
    @Mock private ComplaintLocationResolver locationResolver;
    @Mock private ComplaintRoutingHook routingHook;
    @Mock private ComplaintAnalysisHook analysisHook;
    @Mock private ComplaintEvidencePort evidencePort;

    private ComplaintService service;
    private Municipality municipality;
    private UserAccount citizen;
    private Category waterCategory;
    private MunicipalArea ward;

    @BeforeEach
    void setUp() throws Exception {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());
        service = new ComplaintService(
                complaints, statusHistory, municipalities, wards, categories, users,
                locationResolver, routingHook, analysisHook, evidencePort,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC), txManager);

        municipality = instantiate(Municipality.class);
        setField(municipality, "id", MUNICIPALITY_ID);
        setField(municipality, "code", "pilot");
        citizen = new UserAccount("citizen@example.test", "Citizen", "hash", "active");
        setField(citizen, "id", CITIZEN_ID);
        waterCategory = new Category(municipality, "water_supply", "Water supply", "Water issues");
        setField(waterCategory, "id", CATEGORY_ID);
        ward = instantiate(MunicipalArea.class);
        setField(ward, "id", WARD_ID);
        setField(ward, "code", "ward-1");
        setField(ward, "name", "Ward 1");
    }

    @Test
    void citizenSubmitsWaterShortageComplaintWithoutImageAndCreatesInitialHistory() throws Exception {
        var request = new CreateComplaintRequest(CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, null, null, "Sector 4", null,
                IDEMPOTENCY_KEY);
        byte[] fingerprint = ComplaintFingerprint.forDirectSubmission(
                MUNICIPALITY_ID, CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, "Sector 4", ComplaintSource.MANUAL);
        Complaint saved = submittedComplaint(COMPLAINT_ID, "UL-2026-100001", fingerprint);

        when(complaints.findByCitizenIdAndIdempotencyKey(CITIZEN_ID, IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(waterCategory));
        when(locationResolver.resolve(MUNICIPALITY_ID, 19.01, 72.85))
                .thenReturn(new LocationResolution(true, WARD_ID));
        when(complaints.nextReferenceSequence()).thenReturn(100001L);
        when(complaints.insertSubmitted(eq("UL-2026-100001"), eq(MUNICIPALITY_ID), eq(CITIZEN_ID),
                eq(CATEGORY_ID), eq(WARD_ID), eq("Water shortage"),
                eq("No drinking water supply since morning."), eq(19.01), eq(72.85),
                any(), eq("MANUAL_PIN"), eq(false), eq(false),
                eq("Sector 4"), eq("MANUAL"), eq(IDEMPOTENCY_KEY), any(byte[].class), eq(FIXED_NOW)))
                .thenReturn(COMPLAINT_ID);
        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(saved));
        when(users.getReferenceById(CITIZEN_ID)).thenReturn(citizen);
        when(evidencePort.findAttachedImageIds(COMPLAINT_ID)).thenReturn(List.of());
        when(statusHistory.findByComplaintIdOrderBySequenceNoAsc(COMPLAINT_ID)).thenReturn(List.of());

        SubmissionResult result = service.submitComplaint(ACTOR, request, IDEMPOTENCY_KEY);

        assertThat(result.created()).isTrue();
        assertThat(result.complaint().id()).isEqualTo(COMPLAINT_ID);
        assertThat(result.complaint().referenceNumber()).isEqualTo("UL-2026-100001");
        assertThat(result.complaint().status()).isEqualTo(ComplaintStatus.SUBMITTED);
        assertThat(result.complaint().imageIds()).isEmpty();
        assertThat(result.complaint().municipalAreaId()).isEqualTo(WARD_ID);

        var historyCaptor = ArgumentCaptor.forClass(ComplaintStatusHistory.class);
        verify(statusHistory).saveAndFlush(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getSequenceNo()).isZero();
        assertThat(historyCaptor.getValue().getOldStatus()).isNull();
        assertThat(historyCaptor.getValue().getNewStatus()).isEqualTo(ComplaintStatus.SUBMITTED);

        verify(routingHook).onComplaintSubmitted(MUNICIPALITY_ID, COMPLAINT_ID, CATEGORY_ID);
        verify(analysisHook).onComplaintSubmitted(COMPLAINT_ID, MUNICIPALITY_ID, CATEGORY_ID);
    }

    @Test
    void idempotentReplayReturnsOriginalAndConflictRejectsDifferentPayload() throws Exception {
        byte[] fingerprint = ComplaintFingerprint.forDirectSubmission(
                MUNICIPALITY_ID, CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, "Sector 4", ComplaintSource.MANUAL);
        Complaint existing = submittedComplaint(COMPLAINT_ID, "UL-2026-100001", fingerprint);
        when(complaints.findByCitizenIdAndIdempotencyKey(CITIZEN_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.of(existing));
        when(evidencePort.findAttachedImageIds(COMPLAINT_ID)).thenReturn(List.of());
        when(statusHistory.findByComplaintIdOrderBySequenceNoAsc(COMPLAINT_ID)).thenReturn(List.of());

        var sameRequest = new CreateComplaintRequest(CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, null, null, "Sector 4", null,
                IDEMPOTENCY_KEY);
        SubmissionResult replay = service.submitComplaint(ACTOR, sameRequest, IDEMPOTENCY_KEY);
        assertThat(replay.created()).isFalse();
        assertThat(replay.complaint().id()).isEqualTo(COMPLAINT_ID);
        verify(routingHook, never()).onComplaintSubmitted(any(), any(), any());
        verify(analysisHook, never()).onComplaintSubmitted(any(), any(), any());

        var differentRequest = new CreateComplaintRequest(CATEGORY_ID, "Different title",
                "Different description.", 19.01, 72.85, null, null, "Sector 4", null, IDEMPOTENCY_KEY);
        assertThatThrownBy(() -> service.submitComplaint(ACTOR, differentRequest, IDEMPOTENCY_KEY))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);
                });
    }

    @Test
    void concurrentDuplicateSubmissionRecoversViaConstraintViolationAndReturnsSingleComplaint() throws Exception {
        byte[] fingerprint = ComplaintFingerprint.forDirectSubmission(
                MUNICIPALITY_ID, CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, "Sector 4", ComplaintSource.MANUAL);
        Complaint winner = submittedComplaint(COMPLAINT_ID, "UL-2026-100001", fingerprint);
        var insertedRef = new AtomicReference<Complaint>();
        var insertAttempts = new AtomicInteger();

        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(waterCategory));
        when(locationResolver.resolve(MUNICIPALITY_ID, 19.01, 72.85))
                .thenReturn(new LocationResolution(true, WARD_ID));
        when(complaints.nextReferenceSequence()).thenReturn(100001L);
        when(users.getReferenceById(CITIZEN_ID)).thenReturn(citizen);
        when(evidencePort.findAttachedImageIds(COMPLAINT_ID)).thenReturn(List.of());
        when(statusHistory.findByComplaintIdOrderBySequenceNoAsc(COMPLAINT_ID)).thenReturn(List.of());
        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(winner));
        when(complaints.findByCitizenIdAndIdempotencyKey(CITIZEN_ID, IDEMPOTENCY_KEY))
                .thenAnswer(inv -> Optional.ofNullable(insertedRef.get()));
        when(complaints.insertSubmitted(anyString(), any(), any(), any(), any(), anyString(), anyString(),
                anyDouble(), anyDouble(), any(), anyString(), anyBoolean(), anyBoolean(),
                any(), anyString(), eq(IDEMPOTENCY_KEY), any(), any()))
                .thenAnswer(inv -> {
                    if (insertAttempts.incrementAndGet() == 1) {
                        insertedRef.set(winner);
                        return COMPLAINT_ID;
                    }
                    throw new DataIntegrityViolationException("duplicate",
                            new ConstraintViolationException("unique violation",
                                    new SQLException("duplicate key"), "uq_complaints_citizen_idempotency"));
                });

        var request = new CreateComplaintRequest(CATEGORY_ID, "Water shortage",
                "No drinking water supply since morning.", 19.01, 72.85, null, null, "Sector 4", null,
                IDEMPOTENCY_KEY);
        var barrier = new CyclicBarrier(2);
        Callable<SubmissionResult> call = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return service.submitComplaint(ACTOR, request, IDEMPOTENCY_KEY);
        };

        try (var pool = Executors.newFixedThreadPool(2)) {
            var f1 = pool.submit(call);
            var f2 = pool.submit(call);
            var r1 = f1.get(10, TimeUnit.SECONDS);
            var r2 = f2.get(10, TimeUnit.SECONDS);
            assertThat(List.of(r1.created(), r2.created())).containsExactlyInAnyOrder(true, false);
            assertThat(r1.complaint().id()).isEqualTo(COMPLAINT_ID);
            assertThat(r2.complaint().id()).isEqualTo(COMPLAINT_ID);
        }
    }

    @Test
    void enforcesOwnershipFlagsOutOfAreaForReviewAndValidatesIncompleteDraft() throws Exception {
        var otherActor = new AuthPrincipal(OTHER_CITIZEN_ID, MUNICIPALITY_ID, SESSION_ID);
        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, OTHER_CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getMyComplaint(otherActor, COMPLAINT_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.NOT_FOUND));

        var request = new CreateComplaintRequest(CATEGORY_ID, "Water shortage",
                "No water", 10.0, 10.0, null, null, null, null, IDEMPOTENCY_KEY);
        byte[] fp = ComplaintFingerprint.forDirectSubmission(
                MUNICIPALITY_ID, CATEGORY_ID, "Water shortage", "No water", 10.0, 10.0, null, ComplaintSource.MANUAL);
        Complaint outOfAreaComplaint = submittedComplaint(COMPLAINT_ID, "UL-2026-100002", fp);
        setField(outOfAreaComplaint, "outOfArea", true);
        setField(outOfAreaComplaint, "needsLocationReview", true);

        when(complaints.findByCitizenIdAndIdempotencyKey(CITIZEN_ID, IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(waterCategory));
        when(locationResolver.resolve(MUNICIPALITY_ID, 10.0, 10.0)).thenReturn(new LocationResolution(false, null));
        when(complaints.nextReferenceSequence()).thenReturn(100002L);
        when(complaints.insertSubmitted(eq("UL-2026-100002"), eq(MUNICIPALITY_ID), eq(CITIZEN_ID),
                eq(CATEGORY_ID), any(), eq("Water shortage"), eq("No water"), eq(10.0), eq(10.0),
                any(), eq("MANUAL_PIN"), eq(true), eq(true),
                any(), eq("MANUAL"), eq(IDEMPOTENCY_KEY), any(), eq(FIXED_NOW)))
                .thenReturn(COMPLAINT_ID);
        when(complaints.findByIdAndCitizenIdAndMunicipalityId(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(outOfAreaComplaint));
        when(users.getReferenceById(CITIZEN_ID)).thenReturn(citizen);
        when(evidencePort.findAttachedImageIds(COMPLAINT_ID)).thenReturn(List.of());
        when(statusHistory.findByComplaintIdOrderBySequenceNoAsc(COMPLAINT_ID)).thenReturn(List.of());

        SubmissionResult outResult = service.submitComplaint(ACTOR, request, IDEMPOTENCY_KEY);
        assertThat(outResult.complaint().outOfArea()).isTrue();
        assertThat(outResult.complaint().needsLocationReview()).isTrue();

        Complaint emptyDraft = Complaint.newDraft(municipality, citizen, null, null, null, null, ComplaintSource.MANUAL);
        setField(emptyDraft, "id", COMPLAINT_ID);
        when(complaints.findOwnedForUpdate(COMPLAINT_ID, CITIZEN_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(emptyDraft));
        assertThatThrownBy(() -> service.submitDraft(ACTOR, COMPLAINT_ID, IDEMPOTENCY_KEY))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(api.response().error().validationErrors()).hasSize(5);
                });
    }

    @Test
    void rejectsInactiveCategoryOnSubmission() throws Exception {
        var inactive = new Category(municipality, "old", "Old", null);
        setField(inactive, "id", CATEGORY_ID);
        inactive.setActive(false);

        when(complaints.findByCitizenIdAndIdempotencyKey(CITIZEN_ID, IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(inactive));

        var request = new CreateComplaintRequest(CATEGORY_ID, "Water shortage",
                "No water", 19.01, 72.85, null, null, null, null, IDEMPOTENCY_KEY);
        assertThatThrownBy(() -> service.submitComplaint(ACTOR, request, IDEMPOTENCY_KEY))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INACTIVE_REFERENCE));
    }

    private Complaint submittedComplaint(UUID id, String ref, byte[] fingerprint) throws Exception {
        Complaint complaint = Complaint.newDraft(municipality, citizen, waterCategory,
                "Water shortage", "No drinking water supply since morning.", "Sector 4", ComplaintSource.MANUAL);
        setField(complaint, "id", id);
        setField(complaint, "referenceNumber", ref);
        setField(complaint, "municipalArea", ward);
        setField(complaint, "latitude", 19.01);
        setField(complaint, "longitude", 72.85);
        setField(complaint, "status", ComplaintStatus.SUBMITTED);
        setField(complaint, "idempotencyKey", IDEMPOTENCY_KEY);
        setField(complaint, "requestFingerprint", fingerprint);
        setField(complaint, "submittedAt", FIXED_NOW);
        return complaint;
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
}
