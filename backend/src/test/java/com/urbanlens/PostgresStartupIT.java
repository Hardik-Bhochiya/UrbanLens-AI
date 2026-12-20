package com.urbanlens;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
class PostgresStartupIT {
    @Test
    void startupAppliesFlywayAndChecksPostgresHealth(@Autowired TestRestTemplate http, @Autowired Flyway flyway,
            @Autowired JdbcTemplate database) {
        assertThat(flyway.info().applied()).anySatisfy(migration ->
                assertThat(migration.getVersion().getVersion()).isEqualTo("1"));
        assertThat(database.queryForObject("SELECT ST_SRID(ST_SetSRID(ST_MakePoint(72.8, 19.1), 4326))",
                Integer.class)).isEqualTo(4326);
        assertThat(database.queryForObject("SELECT '[1,2]'::vector <-> '[1,2]'::vector", Double.class)).isZero();

        var readiness = http.getForEntity("/actuator/health", JsonNode.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
        var readinessBody = Objects.requireNonNull(readiness.getBody());
        assertThat(readinessBody.path("status").asText()).isEqualTo("UP");
        assertThat(readinessBody.size()).isEqualTo(1);
        var livenessBody = Objects.requireNonNull(http.getForObject("/api/health", JsonNode.class));
        assertThat(livenessBody.path("data").asText()).isEqualTo("UP");
    }
}
