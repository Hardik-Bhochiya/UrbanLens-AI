package com.urbanlens;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.audit.dto.AuditEventResponse;
import com.urbanlens.audit.service.AuditService;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.category.dto.CategoryDtos.CategoryResponse;
import com.urbanlens.category.dto.CategoryDtos.PublicCategoryResponse;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.common.PageResponse;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.department.dto.DepartmentDtos.DepartmentResponse;
import com.urbanlens.department.service.DepartmentAdminService;
import com.urbanlens.evidence.service.DatabaseComplaintEvidencePort;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.location.PostGisComplaintLocationResolver;
import com.urbanlens.location.repository.SpatialRepository;
import com.urbanlens.location.service.LocationService;
import com.urbanlens.municipality.dto.MunicipalityDtos.MunicipalAreaResponse;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class MasterDataAuthorizationTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SESSION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID DEPT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID CATEGORY_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID WARD_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");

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
    void anonymousRequestsToSecuredMasterDataRoutesReturn401() throws Exception {
        for (String path : List.of(
                "/api/v1/admin/municipality",
                "/api/v1/admin/wards",
                "/api/v1/admin/departments",
                "/api/v1/admin/categories",
                "/api/v1/admin/category-departments",
                "/api/v1/admin/audit-events",
                "/api/v1/categories")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
        }
        mvc.perform(post("/api/v1/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", "pothole", "name", "Pothole"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicCategoryEndpointAllowsAnonymousReadOnlyAccessAndValidatesParams() throws Exception {
        var sample = new PublicCategoryResponse(CATEGORY_ID, "road_damage", "Road damage", "Potholes");
        when(categoryService.listPublicActiveCategories(eq(0), eq(20)))
                .thenReturn(new PageResponse<>(List.of(sample), 0, 20, 1, 1, false));

        mvc.perform(get("/api/v1/public/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].code").value("road_damage"))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mvc.perform(get("/api/v1/public/categories?page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/v1/public/categories?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void nonAdminRolesAreForbiddenFromModifyingOrReadingAdminMasterData() throws Exception {
        for (Role role : List.of(Role.CITIZEN, Role.OFFICER, Role.CMO)) {
            String token = tokenFor(role);
            mvc.perform(get("/api/v1/admin/departments").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
            mvc.perform(post("/api/v1/admin/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("code", "trees", "name", "Fallen trees"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
            mvc.perform(get("/api/v1/admin/audit-events").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void deleteMethodsOnMasterDataAreDenied() throws Exception {
        String adminToken = tokenFor(Role.ADMIN);
        for (String path : List.of(
                "/api/v1/admin/wards/" + WARD_ID,
                "/api/v1/admin/departments/" + DEPT_ID,
                "/api/v1/admin/categories/" + CATEGORY_ID,
                "/api/v1/admin/category-departments/" + UUID.randomUUID())) {
            mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void citizenCanReadActiveCategoriesForOwnMunicipality() throws Exception {
        String citizenToken = tokenFor(Role.CITIZEN);
        var sample = new PublicCategoryResponse(CATEGORY_ID, "streetlights", "Streetlights", "Lamp issues");
        when(categoryService.listActiveCategories(any(AuthPrincipal.class), eq(0), eq(10)))
                .thenReturn(new PageResponse<>(List.of(sample), 0, 10, 1, 1, false));
        when(categoryService.getActiveCategory(any(AuthPrincipal.class), eq(CATEGORY_ID))).thenReturn(sample);

        mvc.perform(get("/api/v1/categories?page=0&size=10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].code").value("streetlights"));
        mvc.perform(get("/api/v1/categories/{id}", CATEGORY_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + citizenToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Streetlights"));
    }

    @Test
    void adminCanManageMasterDataAndReadAuditEvents() throws Exception {
        String adminToken = tokenFor(Role.ADMIN);
        var now = Instant.parse("2026-12-20T05:00:00Z");

        var ward = new MunicipalAreaResponse(WARD_ID, MUNICIPALITY_ID, "ward-3", "Ward 3", true, 0L,
                "MULTIPOLYGON(((72.8 18.9,72.9 18.9,72.9 19.0,72.8 19.0,72.8 18.9)))", now, now);
        when(municipalityAdminService.createWard(any(AuthPrincipal.class), any())).thenReturn(ward);

        var dept = new DepartmentResponse(DEPT_ID, MUNICIPALITY_ID, "parks", "Parks", true, false, 0L, now, now);
        when(departmentAdminService.createDepartment(any(AuthPrincipal.class), any())).thenReturn(dept);

        var category = new CategoryResponse(CATEGORY_ID, MUNICIPALITY_ID, "fallen_trees", "Fallen trees",
                "Tree blocking road", true, 0L, now, now);
        when(categoryService.createCategory(any(AuthPrincipal.class), any())).thenReturn(category);

        var event = new AuditEventResponse(UUID.randomUUID(), MUNICIPALITY_ID, USER_ID,
                "category.created", "category", CATEGORY_ID, UUID.randomUUID(), now);
        when(auditService.list(any(AuthPrincipal.class), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(event), 0, 20, 1, 1, false));

        mvc.perform(post("/api/v1/admin/wards").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "code", "ward-3",
                                "name", "Ward 3",
                                "boundaryWkt", "MULTIPOLYGON(((72.8 18.9,72.9 18.9,72.9 19.0,72.8 19.0,72.8 18.9)))"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("ward-3"));

        mvc.perform(post("/api/v1/admin/departments").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", "parks", "name", "Parks"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("parks"));

        mvc.perform(post("/api/v1/admin/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "code", "fallen_trees",
                                "name", "Fallen trees",
                                "description", "Tree blocking road"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("fallen_trees"));

        mvc.perform(get("/api/v1/admin/audit-events").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("category.created"));

        verify(categoryService).createCategory(any(AuthPrincipal.class), any());
    }

    @Test
    void adminValidationRejectsInvalidPayloadsAndUnknownFields() throws Exception {
        String adminToken = tokenFor(Role.ADMIN);

        mvc.perform(post("/api/v1/admin/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", "BAD CODE", "name", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/v1/admin/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "code", "valid_code",
                                "name", "Valid",
                                "municipalityId", UUID.randomUUID().toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));

        mvc.perform(patch("/api/v1/admin/departments/{id}/status", DEPT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        mvc.perform(get("/api/v1/admin/departments?size=0")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    private String tokenFor(Role role) {
        var principal = new AuthPrincipal(USER_ID, MUNICIPALITY_ID, SESSION_ID);
        when(sessions.isActive(principal)).thenReturn(true);
        Set<UUID> departments = role == Role.OFFICER ? Set.of(DEPT_ID) : Set.of();
        when(users.findActiveMember(USER_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(
                new UserProfile(USER_ID, "user@example.test", "Test User", MUNICIPALITY_ID, "pilot",
                        Set.of(role), departments)));
        Instant now = Instant.now();
        return jwtTokens.issue(principal, now, now.plusSeconds(600));
    }
}
