package com.urbanlens;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.department.service.DepartmentAdminService;
import com.urbanlens.evidence.service.DatabaseComplaintEvidencePort;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.location.PostGisComplaintLocationResolver;
import com.urbanlens.location.repository.SpatialRepository;
import com.urbanlens.location.service.LocationService;
import com.urbanlens.municipality.service.MunicipalityAdminService;
import com.urbanlens.user.UserIdentityRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import static com.urbanlens.common.RequestCorrelationFilter.HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class HealthTest {
    @MockitoBean
    private AuthSessionRepository sessions;

    @MockitoBean
    private UserIdentityRepository users;

    @MockitoBean
    private MunicipalityAdminService municipalityAdminService;

    @MockitoBean
    private DepartmentAdminService departmentAdminService;

    @MockitoBean
    private CategoryService categoryService;

    @MockitoBean
    private AuditService auditService;

    @MockitoBean
    private ComplaintService complaintService;

    @MockitoBean
    private PostGisComplaintLocationResolver locationResolver;

    @MockitoBean
    private EvidenceService evidenceService;

    @MockitoBean
    private DatabaseComplaintEvidencePort evidencePort;

    @MockitoBean
    private SpatialRepository spatialRepository;

    @MockitoBean
    private LocationService locationService;

    @Test
    void healthResponsesPreserveTheirPublicContracts(@Autowired MockMvc mvc) throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(content().json("""
                        {"success":true,"data":"UP","error":null}
                        """, JsonCompareMode.STRICT));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(content().json("""
                        {"status":"UP"}
                        """, JsonCompareMode.STRICT));
        mvc.perform(get("/api/health").header(HttpHeaders.AUTHORIZATION, "Bearer irrelevant-token"))
                .andExpect(status().isOk());
    }

    @Test
    void allOtherRoutesAndMethodsAreDenied(@Autowired MockMvc mvc) throws Exception {
        expectGetDenied(mvc, "/api/private");
        expectGetDenied(mvc, "/actuator/env");
        expectGetDenied(mvc, "/actuator/health/db");
        expectGetDenied(mvc, "/actuator");
        mvc.perform(post("/api/health")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
    }

    @Test
    void correlationIdIsEchoedOrGeneratedEvenForDeniedRequests(@Autowired MockMvc mvc) throws Exception {
        String correlationId = "c510d7fe-6987-4240-9422-93627607dbcf";
        mvc.perform(get("/api/private").header(HEADER, correlationId)).andExpect(status().isForbidden())
                .andExpect(header().string(HEADER, correlationId));

        var result = mvc.perform(get("/api/health").header(HEADER, "not-a-correlation-id")).andReturn();
        String generated = result.getResponse().getHeader(HEADER);
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
    }

    @Test
    void browserCanReadCorrelationHeaderFromAllowedOrigin(@Autowired MockMvc mvc) throws Exception {
        String origin = "http://localhost:5173";
        mvc.perform(options("/api/health").header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, HEADER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin));
        mvc.perform(get("/api/health").header(HttpHeaders.ORIGIN, origin))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HEADER));
        mvc.perform(get("/api/health").header(HttpHeaders.ORIGIN, "https://untrusted.example"))
                .andExpect(status().isForbidden());
    }

    private static void expectGetDenied(MockMvc mvc, @NonNull String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
    }
}
