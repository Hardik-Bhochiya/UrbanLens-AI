package com.urbanlens;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.audit.service.AuditService;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.complaint.controller.ComplaintController;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintDetailResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintSummaryResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.StatusHistoryEntryResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.SubmissionResult;
import com.urbanlens.complaint.entity.ComplaintPriority;
import com.urbanlens.complaint.entity.ComplaintSource;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.department.service.DepartmentAdminService;
import com.urbanlens.evidence.service.DatabaseComplaintEvidencePort;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.location.PostGisComplaintLocationResolver;
import com.urbanlens.location.entity.LocationSource;
import com.urbanlens.location.repository.SpatialRepository;
import com.urbanlens.location.service.LocationService;
import com.urbanlens.municipality.service.MunicipalityAdminService;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.JwtTokens;
import com.urbanlens.security.Role;
import com.urbanlens.user.UserIdentityRepository;
import com.urbanlens.user.dto.UserProfile;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class ComplaintApiTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CITIZEN_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SESSION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID CATEGORY_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID COMPLAINT_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID WARD_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final UUID IDEMPOTENCY_KEY = UUID.fromString("77777777-7777-7777-7777-777777777777");

    @Autowired private MockMvc mvc;
    @Autowired private JwtTokens jwtTokens;
    @Autowired private ObjectMapper json;

    @MockitoBean private AuthSessionRepository sessions;
    @MockitoBean private UserIdentityRepository users;
    @MockitoBean private MunicipalityAdminService municipalityAdminService;
    @MockitoBean private DepartmentAdminService departmentAdminService;
    @MockitoBean private CategoryService categoryService;
    @MockitoBean private AuditService auditService;
    @MockitoBean private ComplaintService complaintService;
    @MockitoBean private PostGisComplaintLocationResolver locationResolver;
    @MockitoBean private EvidenceService evidenceService;
    @MockitoBean private DatabaseComplaintEvidencePort evidencePort;
    @MockitoBean private SpatialRepository spatialRepository;
    @MockitoBean private LocationService locationService;

    @Test
    void anonymousRequestsToAllComplaintRoutesReturn401() throws Exception {
        mvc.perform(post("/api/v1/complaints/drafts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(patch("/api/v1/complaints/drafts/{id}", COMPLAINT_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/complaints/drafts/{id}/submit", COMPLAINT_ID))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/complaints").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/complaints/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/complaints/{id}", COMPLAINT_ID)).andExpect(status().isUnauthorized());
    }

    @Test
    void citizenSubmitsTextOnlyWaterShortageComplaintWithoutImageAndSupportsIdempotentReplay() throws Exception {
        String token = citizenToken();
        var detail = sampleSubmittedDetail();
        when(complaintService.submitComplaint(any(AuthPrincipal.class), any(), eq(IDEMPOTENCY_KEY)))
                .thenReturn(new SubmissionResult(detail, true))
                .thenReturn(new SubmissionResult(detail, false));

        var payload = Map.of(
                "categoryId", CATEGORY_ID.toString(),
                "title", "Water shortage in Block B",
                "description", "No water supply since yesterday morning across Block B.",
                "latitude", 19.01,
                "longitude", 72.85,
                "address", "Block B, Main Road");

        mvc.perform(post("/api/v1/complaints")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(COMPLAINT_ID.toString()))
                .andExpect(jsonPath("$.data.referenceNumber").value("UL-2026-100001"))
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.priority").value("NORMAL"))
                .andExpect(jsonPath("$.data.source").value("MANUAL"))
                .andExpect(jsonPath("$.data.imageIds.length()").value(0));

        // Identical retry returns 200 OK with the same complaint ID and reference number.
        mvc.perform(post("/api/v1/complaints")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(COMPLAINT_ID.toString()))
                .andExpect(jsonPath("$.data.referenceNumber").value("UL-2026-100001"));
    }

    @Test
    void rejectsCitizenSupplyingProtectedOrIdentityFields() throws Exception {
        String token = citizenToken();
        for (String forbiddenField : List.of(
                "status", "priority", "departmentId", "assignedDepartmentId",
                "citizenId", "userId", "municipalityId", "referenceNumber")) {
            mvc.perform(post("/api/v1/complaints")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "categoryId", CATEGORY_ID.toString(),
                                    "title", "Water shortage",
                                    "description", "No water",
                                    "latitude", 19.01,
                                    "longitude", 72.85,
                                    forbiddenField, "injected"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));
        }
    }

    @Test
    void validatesRequiredFieldsCoordinatesAndIdempotencyKeyConsistency() throws Exception {
        String token = citizenToken();

        // Missing idempotency key in both header and body.
        mvc.perform(post("/api/v1/complaints")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", CATEGORY_ID.toString(),
                                "title", "Water shortage",
                                "description", "No water",
                                "latitude", 19.01,
                                "longitude", 72.85))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.validationErrors[0].field").value("idempotencyKey"));

        // Mismatched header and body idempotency keys.
        mvc.perform(post("/api/v1/complaints")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", CATEGORY_ID.toString(),
                                "title", "Water shortage",
                                "description", "No water",
                                "latitude", 19.01,
                                "longitude", 72.85,
                                "idempotencyKey", UUID.randomUUID().toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.validationErrors[0].code").value("Mismatch"));

        // Invalid latitude > 90.
        mvc.perform(post("/api/v1/complaints")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", CATEGORY_ID.toString(),
                                "title", "Water shortage",
                                "description", "No water",
                                "latitude", 95.0,
                                "longitude", 72.85))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void draftLifecycleAndPaginatedListingWorkAndDisallowedMethodsAreDenied() throws Exception {
        String token = citizenToken();
        var now = Instant.parse("2026-12-20T05:30:00Z");
        var draft = new ComplaintDetailResponse(
                COMPLAINT_ID, null, MUNICIPALITY_ID, CITIZEN_ID, CATEGORY_ID, "water_supply", "Water supply",
                WARD_ID, "ward-1", "Ward 1", null, "Water shortage", "Low pressure",
                19.01, 72.85, null, LocationSource.MANUAL_PIN, false, false, null,
                ComplaintSource.MANUAL, ComplaintStatus.DRAFT, ComplaintPriority.NORMAL,
                null, List.of(),
                List.of(new StatusHistoryEntryResponse(UUID.randomUUID(), 0L, null, ComplaintStatus.DRAFT,
                        CITIZEN_ID, "draft_created", now)),
                null, 0L, now, now);

        when(complaintService.createDraft(any(AuthPrincipal.class), any())).thenReturn(draft);
        when(complaintService.updateDraft(any(AuthPrincipal.class), eq(COMPLAINT_ID), any())).thenReturn(draft);
        when(complaintService.submitDraft(any(AuthPrincipal.class), eq(COMPLAINT_ID), eq(IDEMPOTENCY_KEY)))
                .thenReturn(new SubmissionResult(sampleSubmittedDetail(), true));

        mvc.perform(post("/api/v1/complaints/drafts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("title", "Water shortage"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        mvc.perform(patch("/api/v1/complaints/drafts/{id}", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("description", "Low pressure"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        mvc.perform(post("/api/v1/complaints/drafts/{id}/submit", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(ComplaintController.IDEMPOTENCY_HEADER, IDEMPOTENCY_KEY.toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"));

        var summary = new ComplaintSummaryResponse(
                COMPLAINT_ID, "UL-2026-100001", MUNICIPALITY_ID, CITIZEN_ID, CATEGORY_ID,
                "water_supply", "Water supply", WARD_ID, "ward-1", "Ward 1", null,
                "Water shortage in Block B", 19.01, 72.85, null, LocationSource.MANUAL_PIN, false, false,
                "Block B, Main Road",
                ComplaintSource.MANUAL, ComplaintStatus.SUBMITTED, ComplaintPriority.NORMAL,
                now, 0L, now, now);
        when(complaintService.listMyComplaints(any(AuthPrincipal.class),
                eq(ComplaintStatus.SUBMITTED), eq(CATEGORY_ID), eq(0), eq(10)))
                .thenReturn(new PageResponse<>(List.of(summary), 0, 10, 1, 1, false));

        mvc.perform(get("/api/v1/complaints/me?status=SUBMITTED&categoryId={cat}&page=0&size=10", CATEGORY_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].referenceNumber").value("UL-2026-100001"));

        mvc.perform(get("/api/v1/complaints/me?size=101")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        when(complaintService.getMyComplaint(any(AuthPrincipal.class), eq(COMPLAINT_ID)))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND));
        mvc.perform(get("/api/v1/complaints/{id}", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/complaints/{id}", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/complaints/{id}", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(complaintService).submitDraft(any(AuthPrincipal.class), eq(COMPLAINT_ID), eq(IDEMPOTENCY_KEY));
    }

    private String citizenToken() {
        var principal = new AuthPrincipal(CITIZEN_ID, MUNICIPALITY_ID, SESSION_ID);
        when(sessions.isActive(principal)).thenReturn(true);
        when(users.findActiveMember(CITIZEN_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(
                new UserProfile(CITIZEN_ID, "citizen@example.test", "Citizen", MUNICIPALITY_ID, "pilot",
                        Set.of(Role.CITIZEN), Set.of())));
        Instant now = Instant.now();
        return jwtTokens.issue(principal, now, now.plusSeconds(600));
    }

    private static ComplaintDetailResponse sampleSubmittedDetail() {
        var now = Instant.parse("2026-12-20T05:30:00Z");
        return new ComplaintDetailResponse(
                COMPLAINT_ID, "UL-2026-100001", MUNICIPALITY_ID, CITIZEN_ID, CATEGORY_ID,
                "water_supply", "Water supply", WARD_ID, "ward-1", "Ward 1", null,
                "Water shortage in Block B", "No water supply since yesterday morning across Block B.",
                19.01, 72.85, null, LocationSource.MANUAL_PIN, false, false, "Block B, Main Road",
                ComplaintSource.MANUAL, ComplaintStatus.SUBMITTED, ComplaintPriority.NORMAL,
                IDEMPOTENCY_KEY, List.of(),
                List.of(new StatusHistoryEntryResponse(UUID.randomUUID(), 0L, null, ComplaintStatus.SUBMITTED,
                        CITIZEN_ID, "citizen_submitted", now)),
                now, 0L, now, now);
    }
}
