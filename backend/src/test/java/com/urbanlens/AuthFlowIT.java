package com.urbanlens;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.NonNull;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class AuthFlowIT {
    private static final String PASSWORD = "fixture-auth-passphrase";
    private static final String AUTH = "/api/v1/auth";
    private static final String ADMIN_USERS = "/api/v1/admin/users";
    private final List<Municipality> municipalities = new ArrayList<>();
    private final List<UUID> fixtureDepartments = new ArrayList<>();
    private final List<String> fixtureEmails = new ArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate database;
    @Autowired private ObjectMapper json;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JwtEncoder signer;
    @Autowired private JwtDecoder decoder;
    private Municipality pilot;

    @BeforeEach
    void createPilot() {
        UUID pilotId = Objects.requireNonNull(database.queryForObject(
                "SELECT id FROM municipalities WHERE code = 'pilot'", UUID.class));
        UUID departmentId = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO departments (municipality_id, code, name)
                VALUES (?, ?, 'Fixture roads department') RETURNING id
                """, UUID.class, pilotId, "fr01-" + UUID.randomUUID()));
        fixtureDepartments.add(departmentId);
        pilot = new Municipality(pilotId, "pilot", departmentId);
    }

    @AfterEach
    void removeOnlyTestFixtures() {
        for (String email : fixtureEmails) {
            database.update("DELETE FROM auth_sessions WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM user_roles WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM department_members WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
            database.update("DELETE FROM users WHERE email = ?", email);
        }
        for (UUID departmentId : fixtureDepartments) {
            database.update("DELETE FROM departments WHERE id = ?", departmentId);
        }
        for (Municipality municipality : municipalities) {
            database.update("DELETE FROM departments WHERE id = ?", municipality.departmentId());
            database.update("DELETE FROM municipalities WHERE id = ?", municipality.id());
        }
    }

    @Test
    void registersOnlyCitizensValidatesInputAndEnforcesNormalizedUniqueness() throws Exception {
        String email = fixtureEmail();
        var escalatingRequest = Map.of("email", email, "displayName", "Citizen", "password", PASSWORD,
                "roles", List.of("ADMIN"));
        send(AUTH + "/register", escalatingRequest).andExpect(status().isBadRequest());
        assertThat(database.queryForObject("SELECT count(*) FROM users WHERE email = ?", Long.class, email)).isZero();

        var cityInjectedRequest = Map.of("email", email, "displayName", "Citizen", "password", PASSWORD,
                "municipalityCode", pilot.code());
        send(AUTH + "/register", cityInjectedRequest).andExpect(status().isBadRequest());

        send(AUTH + "/register", Map.of("email", "not-email", "displayName", "", "password", "short"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        send(AUTH + "/register", registration(email, "🌳".repeat(19)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.validationErrors[0].field").value("password"));

        send(AUTH + "/register", registration(email.toUpperCase(Locale.ROOT), PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("CITIZEN"));
        String hash = database.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();

        send(AUTH + "/register", registration(email, PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_ALREADY_REGISTERED"));
        assertThat(database.queryForObject("SELECT count(*) FROM users WHERE email = ?", Long.class, email)).isEqualTo(1L);
    }

    @Test
    void rejectsWrongUnknownAndInactiveCredentialsWithoutDisclosingWhich() throws Exception {
        String email = fixtureEmail();
        register(email, pilot);
        assertInvalidLogin(email, "wrong-password", pilot);
        assertInvalidLogin(fixtureEmail(), PASSWORD, pilot);

        database.update("UPDATE users SET status = 'disabled' WHERE email = ?", email);
        assertInvalidLogin(email, PASSWORD, pilot);
    }

    @Test
    void verifiesJwtSignatureIssuerAudienceAndExpiration() throws Exception {
        String email = fixtureEmail();
        UUID userId = register(email, pilot);
        JsonNode tokens = login(email, pilot);
        String valid = tokens.path("accessToken").asText();
        assertThat(tokens.path("expiresIn").asLong()).isEqualTo(600);
        var legitimate = decoder.decode(valid);
        me(valid).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(userId.toString()))
                .andExpect(jsonPath("$.data.passwordHash").doesNotHaveJsonPath())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        Instant now = Instant.now();
        var expired = JwtClaimsSet.builder().claims(claims -> claims.putAll(legitimate.getClaims()))
                .issuedAt(now.minusSeconds(60)).expiresAt(now.minusSeconds(1)).build();
        me(encode(signer, expired)).andExpect(status().isUnauthorized());
        var wrongIssuer = JwtClaimsSet.builder().claims(claims -> claims.putAll(legitimate.getClaims()))
                .issuer("https://another.example").build();
        me(encode(signer, wrongIssuer)).andExpect(status().isUnauthorized());
        var wrongAudience = JwtClaimsSet.builder().claims(claims -> claims.putAll(legitimate.getClaims()))
                .audience(List.of("another-api")).build();
        me(encode(signer, wrongAudience)).andExpect(status().isUnauthorized());

        byte[] otherKey = new byte[32];
        new SecureRandom().nextBytes(otherKey);
        var otherSigner = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(otherKey, "HmacSHA256")));
        var correctClaims = JwtClaimsSet.builder().claims(claims -> claims.putAll(legitimate.getClaims())).build();
        me(encode(otherSigner, correctClaims)).andExpect(status().isUnauthorized());
    }

    @Test
    void rotatesRefreshTokensAndRevokesTheirSessionOnReuseOrLogout() throws Exception {
        String email = fixtureEmail();
        register(email, pilot);
        JsonNode original = login(email, pilot);
        String firstRefresh = original.path("refreshToken").asText();
        JsonNode rotated = data(mvc.perform(post(AUTH + "/refresh").headers(bearer("stale-access-token"))
                        .contentType(MediaType.APPLICATION_JSON_VALUE).content(jsonBody(Map.of("refreshToken", firstRefresh))))
                .andExpect(status().isOk()));
        String secondRefresh = rotated.path("refreshToken").asText();
        assertThat(secondRefresh).isNotEqualTo(firstRefresh);
        me(rotated.path("accessToken").asText()).andExpect(status().isOk());
        send(AUTH + "/refresh", Map.of("refreshToken", firstRefresh)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_REFRESH_TOKEN"));
        me(original.path("accessToken").asText()).andExpect(status().isUnauthorized());
        me(rotated.path("accessToken").asText()).andExpect(status().isUnauthorized());
        send(AUTH + "/refresh", Map.of("refreshToken", secondRefresh)).andExpect(status().isUnauthorized());

        JsonNode freshSession = login(email, pilot);
        String accessToken = freshSession.path("accessToken").asText();
        mvc.perform(post(AUTH + "/logout").headers(bearer(accessToken))).andExpect(status().isNoContent());
        me(accessToken).andExpect(status().isUnauthorized());
        send(AUTH + "/refresh", Map.of("refreshToken", freshSession.path("refreshToken").asText()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentRefreshAllowsOneRotationAndRevokesTheReplayedSession() throws Exception {
        String email = fixtureEmail();
        register(email, pilot);
        JsonNode tokens = login(email, pilot);
        var request = Map.of("refreshToken", tokens.path("refreshToken").asText());
        var start = new CyclicBarrier(2);
        Callable<Integer> refresh = () -> {
            start.await(5, TimeUnit.SECONDS);
            return send(AUTH + "/refresh", request).andReturn().getResponse().getStatus();
        };

        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(refresh);
            var second = workers.submit(refresh);
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 401);
        }
        me(tokens.path("accessToken").asText()).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsAnonymousAndNonAdminAccessToProtectedRoutes() throws Exception {
        mvc.perform(get(AUTH + "/me")).andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        var request = officerRequest(fixtureEmail(), pilot.departmentId());
        send(ADMIN_USERS, request).andExpect(status().isUnauthorized());

        String email = fixtureEmail();
        UUID userId = register(email, pilot);
        String citizenToken = login(email, pilot).path("accessToken").asText();
        createOfficer(request, citizenToken).andExpect(status().isForbidden());
        grant(userId, pilot, "municipal_admin");
        me(citizenToken).andExpect(jsonPath("$.data.roles[?(@ == 'CMO')]").isNotEmpty());
        createOfficer(request, citizenToken).andExpect(status().isForbidden());
        mvc.perform(post(AUTH + "/logout").header(HttpHeaders.COOKIE, "accessToken=" + citizenToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminIsScopedToOwnMunicipalityAndOfficerNeedsAnActiveDepartment() throws Exception {
        String adminEmail = fixtureEmail();
        UUID admin = register(adminEmail, pilot);
        grant(admin, pilot, "admin");
        String adminToken = login(adminEmail, pilot).path("accessToken").asText();

        Municipality other = createMunicipality();
        createOfficer(officerRequest(fixtureEmail(), other.departmentId()), adminToken).andExpect(status().isNotFound());
        String outsiderEmail = fixtureEmail();
        UUID outsider = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO users (email, display_name, password_hash, status)
                VALUES (?, 'Outsider', ?, 'active') RETURNING id
                """, UUID.class, outsiderEmail, passwords.encode(PASSWORD)));
        grant(outsider, other, "citizen");
        changeStatus(outsider, "DISABLED", adminToken).andExpect(status().isNotFound());
        UUID shared = register(fixtureEmail(), pilot);
        grant(shared, other, "citizen");
        changeStatus(shared, "DISABLED", adminToken).andExpect(status().isNotFound());
        changeStatus(admin, "DISABLED", adminToken).andExpect(status().isNotFound());

        String officerEmail = fixtureEmail();
        var workerRequest = Map.of("email", officerEmail, "displayName", "Officer", "password", PASSWORD,
                "departmentId", pilot.departmentId(), "role", "FIELD_WORKER");
        createOfficer(workerRequest, adminToken).andExpect(status().isBadRequest());
        JsonNode officer = data(createOfficer(officerRequest(officerEmail, pilot.departmentId()), adminToken)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.roles[0]").value("OFFICER"))
                .andExpect(jsonPath("$.data.departmentIds[0]").value(pilot.departmentId().toString())));
        UUID officerId = UUID.fromString(officer.path("id").asText());

        JsonNode officerTokens = login(officerEmail, pilot);
        changeStatus(officerId, "DISABLED", adminToken).andExpect(status().isNoContent());
        me(officerTokens.path("accessToken").asText()).andExpect(status().isUnauthorized());
        assertInvalidLogin(officerEmail, PASSWORD, pilot);
        changeStatus(officerId, "ACTIVE", adminToken).andExpect(status().isNoContent());
        send(AUTH + "/refresh", Map.of("refreshToken", officerTokens.path("refreshToken").asText()))
                .andExpect(status().isUnauthorized());

        String afterActivation = login(officerEmail, pilot).path("accessToken").asText();
        database.update("UPDATE department_members SET is_active = false WHERE user_id = ? AND department_id = ?",
                officerId, pilot.departmentId());
        me(afterActivation).andExpect(status().isUnauthorized());
        assertInvalidLogin(officerEmail, PASSWORD, pilot);
    }

    private ResultActions send(@NonNull String path, Object body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON_VALUE).content(jsonBody(body)));
    }

    private ResultActions me(String token) throws Exception {
        return mvc.perform(get(AUTH + "/me").headers(bearer(token)));
    }

    private ResultActions createOfficer(Object request, String token) throws Exception {
        return mvc.perform(post(ADMIN_USERS).headers(bearer(token))
                .contentType(MediaType.APPLICATION_JSON_VALUE).content(jsonBody(request)));
    }

    private ResultActions changeStatus(UUID userId, String state, String token) throws Exception {
        return mvc.perform(patch(ADMIN_USERS + "/{id}/status", userId).headers(bearer(token))
                .contentType(MediaType.APPLICATION_JSON_VALUE).content(jsonBody(Map.of("status", state))));
    }

    private UUID register(String email, Municipality municipality) throws Exception {
        return UUID.fromString(data(send(AUTH + "/register", registration(email, PASSWORD))
                .andExpect(status().isCreated())).path("id").asText());
    }

    private Map<String, String> registration(String email, String password) {
        return Map.of("email", email, "displayName", "Test citizen", "password", password);
    }

    private Map<String, Object> officerRequest(String email, UUID departmentId) {
        return Map.of("email", email, "displayName", "Test officer", "password", PASSWORD, "departmentId", departmentId);
    }

    private JsonNode login(String email, Municipality municipality) throws Exception {
        return data(send(AUTH + "/login", loginRequest(email, PASSWORD))
                .andExpect(status().isOk()).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)));
    }

    private void assertInvalidLogin(String email, String password, Municipality municipality) throws Exception {
        send(AUTH + "/login", loginRequest(email, password)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    private Map<String, String> loginRequest(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    @NonNull
    private String jsonBody(Object body) throws JsonProcessingException {
        return Objects.requireNonNull(json.writeValueAsString(body));
    }

    private String fixtureEmail() {
        String email = "fr01-" + UUID.randomUUID() + "@example.test";
        fixtureEmails.add(email);
        return email;
    }

    private Municipality createMunicipality() {
        String code = "fr01-" + UUID.randomUUID();
        UUID id = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO municipalities (code, name, boundary) VALUES
                    (?, 'FR01 fixture', ST_Multi(ST_MakeEnvelope(72, 19, 73, 20, 4326)))
                RETURNING id
                """, UUID.class, code));
        UUID departmentId = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO departments (municipality_id, code, name)
                VALUES (?, 'roads', 'Fixture roads department') RETURNING id
                """, UUID.class, id));
        var municipality = new Municipality(id, code, departmentId);
        municipalities.add(municipality);
        return municipality;
    }

    private void grant(UUID userId, Municipality municipality, String role) {
        assertThat(database.update("""
                INSERT INTO user_roles (municipality_id, user_id, role_id)
                SELECT ?, ?, id FROM roles WHERE code = ?
                """, municipality.id(), userId, role)).isEqualTo(1);
    }

    @NonNull
    private static HttpHeaders bearer(String token) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(Objects.requireNonNull(token));
        return headers;
    }

    private static String encode(JwtEncoder encoder, JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private record Municipality(UUID id, String code, UUID departmentId) {
    }
}
