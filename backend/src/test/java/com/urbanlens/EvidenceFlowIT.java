package com.urbanlens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.complaint.controller.ComplaintController;
import com.urbanlens.evidence.storage.StorageService;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "urbanlens.storage.provider=local",
        "urbanlens.storage.local-base-path=./target/it-evidence"
})
class EvidenceFlowIT {
    private static final String PASSWORD = "fixture-evidence-passphrase";
    private final List<String> fixtureEmails = new ArrayList<>();
    private final List<UUID> fixtureComplaints = new ArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate database;
    @Autowired private ObjectMapper json;
    @Autowired private StorageService storage;

    @AfterEach
    void cleanupFixtures() {
        for (UUID complaintId : fixtureComplaints) {
            database.update("DELETE FROM evidence_checks WHERE complaint_id = ?", complaintId);
            database.update("DELETE FROM complaint_images WHERE complaint_id = ?", complaintId);
            database.update("DELETE FROM complaint_status_history WHERE complaint_id = ?", complaintId);
            database.update("DELETE FROM complaints WHERE id = ?", complaintId);
        }
        for (String email : fixtureEmails) {
            database.update("DELETE FROM audit_events WHERE actor_user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM auth_sessions WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM department_members WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM user_roles WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM users WHERE email = ?", email);
        }
    }

    @Test
    void fullUploadDuplicateCheckAuthorizationAndRetentionWorkflow() throws Exception {
        String citizenToken = registerAndLogin();
        String otherToken = registerAndLogin();
        String officerToken = createOfficerAndLogin();
        UUID complaintId = createComplaint(citizenToken);

        byte[] png = ImageValidationServiceTest.encodeImage(320, 240, "png");
        var firstFile = new MockMultipartFile("file", "leak1.png", "image/png", png);

        // 1. Upload valid image (missing EXIF must succeed, not reject)
        JsonNode uploaded = data(mvc.perform(multipart("/api/v1/complaints/{id}/images", complaintId)
                        .file(firstFile)
                        .headers(bearer(citizenToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.mediaType").value("image/png"))
                .andExpect(jsonPath("$.data.state").value("AVAILABLE")));

        UUID imageId = UUID.fromString(uploaded.path("id").asText());
        String objectKey = uploaded.path("objectKey").asText();
        assertThat(storage.objectExists(objectKey)).isTrue();
        assertThat(database.queryForObject(
                "SELECT count(*) FROM evidence_checks WHERE complaint_image_id = ? AND reason_code = 'MISSING_EXIF'",
                Long.class, imageId)).isGreaterThanOrEqualTo(1L);

        // 2. Upload identical bytes again -> flagged DUPLICATE_IMAGE
        var dupFile = new MockMultipartFile("file", "leak2.png", "image/png", png);
        JsonNode duplicate = data(mvc.perform(multipart("/api/v1/complaints/{id}/images", complaintId)
                        .file(dupFile)
                        .headers(bearer(citizenToken)))
                .andExpect(status().isCreated()));
        UUID dupImageId = UUID.fromString(duplicate.path("id").asText());
        assertThat(database.queryForObject(
                "SELECT count(*) FROM evidence_checks WHERE complaint_image_id = ? AND reason_code = 'DUPLICATE_IMAGE'",
                Long.class, dupImageId)).isEqualTo(1L);

        // 3. Another citizen cannot read images or obtain access URL
        mvc.perform(get("/api/v1/complaints/{id}/images", complaintId).headers(bearer(otherToken)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/images/{id}/access-url", imageId).headers(bearer(otherToken)))
                .andExpect(status().isNotFound());

        // 4. Officer in same municipality CAN list images and obtain presigned access URL
        mvc.perform(get("/api/v1/complaints/{id}/images", complaintId).headers(bearer(officerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get("/api/v1/images/{id}/access-url", imageId).headers(bearer(officerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").isNotEmpty());

        // 5. Delete succeeds while SUBMITTED and purges object from storage
        mvc.perform(delete("/api/v1/images/{id}", imageId).headers(bearer(citizenToken)))
                .andExpect(status().isNoContent());
        assertThat(storage.objectExists(objectKey)).isFalse();
        assertThat(database.queryForObject("SELECT state FROM complaint_images WHERE id = ?", String.class, imageId))
                .isEqualTo("PURGED");

        // 6. Delete blocked once complaint enters UNDER_REVIEW
        database.update("UPDATE complaints SET status = 'UNDER_REVIEW' WHERE id = ?", complaintId);
        mvc.perform(delete("/api/v1/images/{id}", dupImageId).headers(bearer(citizenToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_COMPLAINT_STATE"));
    }

    private UUID createComplaint(String token) throws Exception {
        UUID categoryId = Objects.requireNonNull(database.queryForObject("""
                SELECT c.id FROM categories c
                JOIN municipalities m ON m.id = c.municipality_id
                WHERE m.code = 'pilot' AND c.code = 'water_supply'
                """, UUID.class));
        JsonNode created = data(mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(token))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", categoryId.toString(),
                                "title", "Water leak with photo",
                                "description", "Testing Phase 6 evidence upload.",
                                "latitude", 18.96,
                                "longitude", 72.85))))
                .andExpect(status().isCreated()));
        UUID id = UUID.fromString(created.path("id").asText());
        fixtureComplaints.add(id);
        return id;
    }

    private String createOfficerAndLogin() throws Exception {
        String email = registerEmail();
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", email, "displayName", "Phase6 Officer", "password", PASSWORD))))
                .andExpect(status().isCreated());
        UUID userId = Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM users WHERE email = ?", UUID.class, email));
        UUID pilotId = Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM municipalities WHERE code = 'pilot'", UUID.class));
        UUID deptId = Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM departments WHERE municipality_id = ? AND code = 'water'", UUID.class, pilotId));
        database.update("""
                INSERT INTO user_roles (municipality_id, user_id, role_id)
                SELECT ?, ?, id FROM roles WHERE code = 'department_officer'
                """, pilotId, userId);
        database.update("INSERT INTO department_members (department_id, user_id) VALUES (?, ?)", deptId, userId);
        return login(email);
    }

    private String registerAndLogin() throws Exception {
        String email = registerEmail();
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", email, "displayName", "Phase6 Citizen", "password", PASSWORD))))
                .andExpect(status().isCreated());
        return login(email);
    }

    private String login(String email) throws Exception {
        return data(mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()))
                .path("accessToken").asText();
    }

    private String registerEmail() {
        String email = "phase6-" + UUID.randomUUID() + "@example.test";
        fixtureEmails.add(email);
        return email;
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
