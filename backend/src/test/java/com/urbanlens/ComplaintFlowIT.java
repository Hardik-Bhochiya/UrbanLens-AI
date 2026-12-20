package com.urbanlens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.complaint.controller.ComplaintController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ComplaintFlowIT {
    private static final String PASSWORD = "fixture-complaint-passphrase";
    private final List<String> fixtureEmails = new ArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate database;
    @Autowired private ObjectMapper json;

    @AfterEach
    void cleanupFixtures() {
        for (String email : fixtureEmails) {
            database.update("""
                    DELETE FROM complaint_status_history
                    WHERE complaint_id IN (SELECT id FROM complaints WHERE citizen_id = (SELECT id FROM users WHERE email = ?))
                    """, email);
            database.update("DELETE FROM complaints WHERE citizen_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM auth_sessions WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM user_roles WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM users WHERE email = ?", email);
        }
    }

    @Test
    void citizenSubmitsWaterShortageComplaintWithoutImageIdempotentlyAndEnforcesOwnership() throws Exception {
        String citizenToken = registerAndLogin();
        String otherToken = registerAndLogin();
        UUID waterCategoryId = findSeededWaterCategoryId();
        UUID key = UUID.randomUUID();

        var body = Map.of(
                "categoryId", waterCategoryId.toString(),
                "title", "Water shortage in Ward 1",
                "description", "No water supply in the residential lane since 6 AM.",
                "latitude", 18.96,
                "longitude", 72.85,
                "address", "Lane 4, Ward 1");

        JsonNode created = data(mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(citizenToken))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, key.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.priority").value("NORMAL"))
                .andExpect(jsonPath("$.data.source").value("MANUAL"))
                .andExpect(jsonPath("$.data.imageIds.length()").value(0))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(1)));

        UUID complaintId = UUID.fromString(created.path("id").asText());
        assertThat(created.path("referenceNumber").asText()).startsWith("UL-");
        assertThat(database.queryForObject(
                "SELECT ST_SRID(location::geometry) FROM complaints WHERE id = ?", Integer.class, complaintId))
                .isEqualTo(4326);

        // Identical retry returns original complaint.
        JsonNode replay = data(mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(citizenToken))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, key.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk()));
        assertThat(UUID.fromString(replay.path("id").asText())).isEqualTo(complaintId);

        // Different payload with the same idempotency key is rejected.
        mvc.perform(post("/api/v1/complaints")
                        .headers(bearer(citizenToken))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, key.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", waterCategoryId.toString(),
                                "title", "Different issue",
                                "description", "Completely different payload.",
                                "latitude", 18.96,
                                "longitude", 72.85))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_CONFLICT"));

        // Another citizen cannot view the complaint.
        mvc.perform(get("/api/v1/complaints/{id}", complaintId).headers(bearer(otherToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void draftLifecycleAndConcurrentSubmissionRaceHandleConstraintsCleanly() throws Exception {
        String token = registerAndLogin();
        UUID waterCategoryId = findSeededWaterCategoryId();

        JsonNode draft = data(mvc.perform(post("/api/v1/complaints/drafts")
                        .headers(bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("title", "Water leak draft"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT")));
        UUID draftId = UUID.fromString(draft.path("id").asText());

        mvc.perform(patch("/api/v1/complaints/drafts/{id}", draftId)
                        .headers(bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "categoryId", waterCategoryId.toString(),
                                "description", "Pipe leakage near corner shop.",
                                "latitude", 18.95,
                                "longitude", 72.84))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/complaints/drafts/{id}/submit", draftId)
                        .headers(bearer(token))
                        .header(ComplaintController.IDEMPOTENCY_HEADER, UUID.randomUUID().toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(2));

        // Concurrent direct submissions with the same idempotency key create exactly one row.
        UUID raceKey = UUID.randomUUID();
        String racePayload = json.writeValueAsString(Map.of(
                "categoryId", waterCategoryId.toString(),
                "title", "Concurrent water outage",
                "description", "Testing concurrent idempotent submission.",
                "latitude", 18.97,
                "longitude", 72.86));
        var barrier = new CyclicBarrier(2);
        Callable<Integer> submit = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return mvc.perform(post("/api/v1/complaints")
                            .headers(bearer(token))
                            .header(ComplaintController.IDEMPOTENCY_HEADER, raceKey.toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(racePayload))
                    .andReturn().getResponse().getStatus();
        };

        try (var pool = Executors.newFixedThreadPool(2)) {
            var s1 = pool.submit(submit);
            var s2 = pool.submit(submit);
            assertThat(List.of(s1.get(15, TimeUnit.SECONDS), s2.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 200);
        }
        assertThat(database.queryForObject(
                "SELECT count(*) FROM complaints WHERE idempotency_key = ?", Long.class, raceKey))
                .isEqualTo(1L);
    }

    private UUID findSeededWaterCategoryId() {
        return Objects.requireNonNull(database.queryForObject("""
                SELECT c.id FROM categories c
                JOIN municipalities m ON m.id = c.municipality_id
                WHERE m.code = 'pilot' AND c.code = 'water_supply'
                """, UUID.class));
    }

    private String registerAndLogin() throws Exception {
        String email = "fr02-" + UUID.randomUUID() + "@example.test";
        fixtureEmails.add(email);
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", email,
                                "displayName", "FR02 Citizen",
                                "password", PASSWORD,
                                "municipalityCode", "pilot"))))
                .andExpect(status().isCreated());
        return data(mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "email", email,
                                "password", PASSWORD,
                                "municipalityCode", "pilot"))))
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
