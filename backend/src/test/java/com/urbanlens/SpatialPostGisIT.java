package com.urbanlens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.complaint.controller.ComplaintController;
import com.urbanlens.location.repository.SpatialRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class SpatialPostGisIT {
    private static final String PASSWORD = "fixture-spatial-passphrase";
    private final List<String> fixtureEmails = new ArrayList<>();
    private final List<UUID> fixtureComplaints = new ArrayList<>();
    private final List<UUID> fixtureIncidents = new ArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate database;
    @Autowired private ObjectMapper json;
    @Autowired private SpatialRepository spatial;

    @AfterEach
    void cleanup() {
        for (UUID incidentId : fixtureIncidents) {
            database.update("DELETE FROM incidents WHERE id = ?", incidentId);
        }
        for (UUID complaintId : fixtureComplaints) {
            database.update("DELETE FROM complaint_status_history WHERE complaint_id = ?", complaintId);
            database.update("DELETE FROM complaints WHERE id = ?", complaintId);
        }
        for (String email : fixtureEmails) {
            database.update("DELETE FROM auth_sessions WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM department_members WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM user_roles WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM users WHERE email = ?", email);
        }
    }

    @Test
    void validatesPostGisContainmentBoundaryEdgeReversedCoordsDistanceAndNearbyQueries() throws Exception {
        assertThat(spatial.isPostGisAvailable()).isTrue();

        UUID pilotId = pilotMunicipalityId();
        String citizenToken = registerAndLogin(false);
        String officerToken = registerAndLogin(true);

        // 1. Inside pilot & inside ward-1 (18.90..19.02, 72.75..72.95)
        mvc.perform(post("/api/v1/locations/validate")
                        .headers(bearer(citizenToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "latitude", 18.96,
                                "longitude", 72.85,
                                "accuracyMeters", 12.5,
                                "locationSource", "BROWSER_GPS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jurisdiction.withinMunicipality").value(true))
                .andExpect(jsonPath("$.data.jurisdiction.wardCode").value("ward-1"))
                .andExpect(jsonPath("$.data.jurisdiction.needsLocationReview").value(false));

        // 2. Exact boundary edge (ST_Covers includes boundary points!)
        assertThat(spatial.isWithinMunicipality(pilotId, 18.90, 72.75)).isTrue();

        // 3. Reversed coordinate order (lat=72.85, lon=18.96) falls outside municipality
        mvc.perform(post("/api/v1/locations/validate")
                        .headers(bearer(citizenToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("latitude", 72.85, "longitude", 18.96))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jurisdiction.withinMunicipality").value(false))
                .andExpect(jsonPath("$.data.jurisdiction.needsLocationReview").value(true));

        // 4. Invalid latitude rejected with 400 VALIDATION_FAILED
        mvc.perform(post("/api/v1/locations/validate")
                        .headers(bearer(citizenToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("latitude", 95.0, "longitude", 72.85))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));

        // 5. Distance calculation on geography (0.01 deg lat ~= 1,112m)
        double dist = spatial.distanceMeters(18.96, 72.85, 18.97, 72.85);
        assertThat(dist).isBetween(1050.0, 1150.0);

        // 6. List wards endpoint
        mvc.perform(get("/api/v1/municipalities/{id}/wards", pilotId).headers(bearer(citizenToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].code").value("ward-1"))
                .andExpect(jsonPath("$.data[0].boundaryWkt").isNotEmpty());
        mvc.perform(get("/api/v1/municipalities/{id}/wards", UUID.randomUUID()).headers(bearer(citizenToken)))
                .andExpect(status().isNotFound());

        // 7. Out-of-area complaint is accepted and flagged for review (not rejected!)
        UUID waterCategoryId = waterCategoryId(pilotId);
        JsonNode outComplaint = data(mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(citizenToken))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", waterCategoryId.toString(),
                                "title", "Out of area report",
                                "description", "Outside pilot polygon.",
                                "latitude", 20.50,
                                "longitude", 74.00,
                                "locationSource", "MANUAL_PIN"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.outOfArea").value(true))
                .andExpect(jsonPath("$.data.needsLocationReview").value(true)));
        fixtureComplaints.add(UUID.fromString(outComplaint.path("id").asText()));

        // 8. Nearby complaint & incident query via PostGIS ST_DWithin
        JsonNode near = data(mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(citizenToken))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", waterCategoryId.toString(),
                                "title", "Near water leak",
                                "description", "Close to search center.",
                                "latitude", 18.961,
                                "longitude", 72.851))))
                .andExpect(status().isCreated()));
        UUID nearComplaintId = UUID.fromString(near.path("id").asText());
        fixtureComplaints.add(nearComplaintId);

        UUID incidentId = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO incidents (municipality_id, category_id, title, status, latitude, longitude, location)
                VALUES (?, ?, 'Main pipe burst', 'OPEN', 18.9605, 72.8505,
                        ST_SetSRID(ST_MakePoint(72.8505, 18.9605), 4326)::geography)
                RETURNING id
                """, UUID.class, pilotId, waterCategoryId));
        fixtureIncidents.add(incidentId);

        // Citizen cannot query nearby staff endpoint
        mvc.perform(get("/api/v1/locations/nearby?latitude=18.96&longitude=72.85&radiusMeters=500")
                        .headers(bearer(citizenToken)))
                .andExpect(status().isForbidden());

        // Officer finds both nearby complaint and nearby incident (excludes out-of-area complaint)
        mvc.perform(get("/api/v1/locations/nearby?latitude=18.96&longitude=72.85&radiusMeters=500")
                        .headers(bearer(officerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.complaints[?(@.id == '" + nearComplaintId + "')]").isNotEmpty())
                .andExpect(jsonPath("$.data.incidents[?(@.id == '" + incidentId + "')]").isNotEmpty());

        // 9. Graceful fallback when Google Maps key is unconfigured
        mvc.perform(post("/api/v1/locations/geocode")
                        .headers(bearer(citizenToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("address", "MG Road"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.manualFallbackAllowed").value(true));
    }

    private UUID pilotMunicipalityId() {
        return Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM municipalities WHERE code = 'pilot'", UUID.class));
    }

    private UUID waterCategoryId(UUID pilotId) {
        return Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM categories WHERE municipality_id = ? AND code = 'water_supply'",
                UUID.class, pilotId));
    }

    private String registerAndLogin(boolean officer) throws Exception {
        String email = "phase7-" + UUID.randomUUID() + "@example.test";
        fixtureEmails.add(email);
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", email, "displayName", "Phase7 User", "password", PASSWORD))))
                .andExpect(status().isCreated());
        if (officer) {
            UUID userId = Objects.requireNonNull(database.queryForObject(
                    "SELECT id FROM users WHERE email = ?", UUID.class, email));
            UUID pilotId = pilotMunicipalityId();
            UUID deptId = Objects.requireNonNull(database.queryForObject(
                    "SELECT id FROM departments WHERE municipality_id = ? AND code = 'water'", UUID.class, pilotId));
            database.update("""
                    INSERT INTO user_roles (municipality_id, user_id, role_id)
                    SELECT ?, ?, id FROM roles WHERE code = 'department_officer'
                    """, pilotId, userId);
            database.update("INSERT INTO department_members (department_id, user_id) VALUES (?, ?)", deptId, userId);
        }
        return data(mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()))
                .path("accessToken").asText();
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    private static HttpHeaders bearer(String token) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(Objects.requireNonNull(token));
        return headers;
    }
}
