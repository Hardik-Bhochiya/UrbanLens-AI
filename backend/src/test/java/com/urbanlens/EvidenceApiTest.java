package com.urbanlens;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.department.service.DepartmentAdminService;
import com.urbanlens.evidence.dto.EvidenceDtos.ComplaintImageResponse;
import com.urbanlens.evidence.dto.EvidenceDtos.ImageAccessUrlResponse;
import com.urbanlens.evidence.entity.ImageState;
import com.urbanlens.evidence.service.DatabaseComplaintEvidencePort;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.location.PostGisComplaintLocationResolver;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class EvidenceApiTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SESSION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID COMPLAINT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID IMAGE_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");

    @Autowired private MockMvc mvc;
    @Autowired private JwtTokens jwtTokens;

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
    void anonymousRequestsReturn401OnAllImageEndpoints() throws Exception {
        var file = new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});
        mvc.perform(multipart("/api/v1/complaints/{id}/images", COMPLAINT_ID).file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(get("/api/v1/complaints/{id}/images", COMPLAINT_ID)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/images/{id}/access-url", IMAGE_ID)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/images/{id}", IMAGE_ID)).andExpect(status().isUnauthorized());
    }

    @Test
    void citizenUploadsListsGetsPresignedUrlAndDeletesImage() throws Exception {
        String token = tokenFor(Role.CITIZEN);
        var now = Instant.parse("2026-12-23T05:00:00Z");
        var img = new ComplaintImageResponse(IMAGE_ID, COMPLAINT_ID, USER_ID, "photo.png",
                "complaints/" + COMPLAINT_ID + "/uuid.png", "image/png", 1024L, "abc",
                320, 240, false, null, null, null, ImageState.AVAILABLE, List.of(), now, now);

        when(evidenceService.uploadImage(any(AuthPrincipal.class), eq(COMPLAINT_ID), any())).thenReturn(img);
        when(evidenceService.listComplaintImages(any(AuthPrincipal.class), any(), eq(COMPLAINT_ID)))
                .thenReturn(List.of(img));
        when(evidenceService.generateAccessUrl(any(AuthPrincipal.class), any(), eq(IMAGE_ID)))
                .thenReturn(new ImageAccessUrlResponse(IMAGE_ID, "http://127.0.0.1:9000/signed",
                        now.plusSeconds(300), "image/png"));

        var file = new MockMultipartFile("file", "photo.png", "image/png", new byte[] {1, 2, 3});
        mvc.perform(multipart("/api/v1/complaints/{id}/images", COMPLAINT_ID).file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(IMAGE_ID.toString()))
                .andExpect(jsonPath("$.data.state").value("AVAILABLE"));

        mvc.perform(get("/api/v1/complaints/{id}/images", COMPLAINT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(IMAGE_ID.toString()));

        mvc.perform(get("/api/v1/images/{id}/access-url", IMAGE_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("http://127.0.0.1:9000/signed"));

        mvc.perform(delete("/api/v1/images/{id}", IMAGE_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    private String tokenFor(Role role) {
        var principal = new AuthPrincipal(USER_ID, MUNICIPALITY_ID, SESSION_ID);
        when(sessions.isActive(principal)).thenReturn(true);
        Set<UUID> departments = role == Role.OFFICER ? Set.of(UUID.randomUUID()) : Set.of();
        when(users.findActiveMember(USER_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(
                new UserProfile(USER_ID, "user@example.test", "Test User", MUNICIPALITY_ID, "pilot",
                        Set.of(role), departments)));
        Instant now = Instant.now();
        return jwtTokens.issue(principal, now, now.plusSeconds(600));
    }
}
