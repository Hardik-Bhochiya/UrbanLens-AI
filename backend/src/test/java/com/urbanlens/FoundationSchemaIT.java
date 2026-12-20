package com.urbanlens;

import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("dev")
class FoundationSchemaIT {
    private static final String BOUNDARY = "MULTIPOLYGON(((72 19,73 19,73 20,72 20,72 19)))";

    @Autowired
    private JdbcTemplate database;

    @Test
    void storesWardBoundariesAndRejectsStaleVersionUpdates() {
        UUID municipality = municipality();
        UUID area = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO municipal_areas (municipality_id, code, name, boundary)
                VALUES (?, 'ward-1', 'Ward 1', ST_GeomFromText(?, 4326))
                RETURNING id
                """, UUID.class, municipality, BOUNDARY));

        assertThat(database.queryForObject("SELECT ST_SRID(boundary) FROM municipal_areas WHERE id = ?",
                Integer.class, area)).isEqualTo(4326);
        String update = """
                UPDATE municipal_areas SET name = ?, updated_at = CURRENT_TIMESTAMP, version = version + 1
                WHERE id = ? AND version = ?
                """;
        assertThat(database.update(update, "Ward One", area, 0)).isEqualTo(1);
        assertThat(database.update(update, "Stale change", area, 0)).isZero();
    }

    @Test
    void rejectsInvalidWardGeometry() {
        UUID municipality = municipality();
        assertThatThrownBy(() -> database.update("""
                INSERT INTO municipal_areas (municipality_id, code, name, boundary)
                VALUES (?, 'ward-1', 'Invalid ward', ST_GeomFromText(
                    'MULTIPOLYGON(((72 19,73 20,73 19,72 20,72 19)))', 4326))
                """, municipality))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_municipal_areas_boundary");
    }

    @Test
    void rejectsRoutingAcrossMunicipalities() {
        UUID municipality = municipality();
        UUID category = category(municipality);
        UUID otherMunicipality = department(municipality(), "roads");

        assertThatThrownBy(() -> route(municipality, category, otherMunicipality, true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_category_departments_department");
    }

    @Test
    void canReplacePrimaryRouteWithoutDeletingHistoricalRoute() {
        UUID municipality = municipality();
        UUID category = category(municipality);
        UUID first = department(municipality, "roads");
        UUID second = department(municipality, "works");

        assertThat(route(municipality, category, first, false)).isEqualTo(1);
        assertThat(route(municipality, category, second, true)).isEqualTo(1);
        database.update("UPDATE category_departments SET is_active = false WHERE department_id = ?", second);
        database.update("UPDATE category_departments SET is_active = true WHERE department_id = ?", first);

        assertThat(database.queryForObject("""
                SELECT department_id FROM category_departments WHERE category_id = ? AND is_active AND is_primary
                """, UUID.class, category)).isEqualTo(first);
    }

    @Test
    void rejectsSecondActivePrimaryRoute() {
        UUID municipality = municipality();
        UUID category = category(municipality);
        UUID first = department(municipality, "roads");
        UUID second = department(municipality, "works");

        route(municipality, category, first, true);
        assertThatThrownBy(() -> route(municipality, category, second, true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ux_category_departments_active_primary");
    }

    @Test
    void protectsUsersWithRevokedRoleGrantsFromHardDeletion() {
        UUID userId = Objects.requireNonNull(database.queryForObject("""
                INSERT INTO users (email, display_name) VALUES (?, 'Fixture') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@example.test"));
        assertThat(database.update("""
                INSERT INTO user_roles (municipality_id, user_id, role_id, is_active)
                SELECT ?, ?, id, false FROM roles WHERE code = 'citizen'
                """, municipality(), userId)).isEqualTo(1);

        assertThatThrownBy(() -> database.update("DELETE FROM users WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_roles_user_id_fkey");
    }

    private UUID municipality() {
        return Objects.requireNonNull(database.queryForObject("""
                INSERT INTO municipalities (code, name, boundary)
                VALUES (?, 'Fixture municipality', ST_GeomFromText(?, 4326))
                RETURNING id
                """, UUID.class, "m-" + UUID.randomUUID(), BOUNDARY));
    }

    private UUID category(UUID municipality) {
        return Objects.requireNonNull(database.queryForObject("""
                INSERT INTO categories (municipality_id, code, name)
                VALUES (?, 'pothole', 'Pothole') RETURNING id
                """, UUID.class, municipality));
    }

    private UUID department(UUID municipality, String code) {
        return Objects.requireNonNull(database.queryForObject("""
                INSERT INTO departments (municipality_id, code, name)
                VALUES (?, ?, 'Fixture department') RETURNING id
                """, UUID.class, municipality, code));
    }

    private int route(UUID municipality, UUID category, UUID department, boolean active) {
        return database.update("""
                INSERT INTO category_departments (municipality_id, category_id, department_id, is_primary, is_active)
                VALUES (?, ?, ?, true, ?)
                """, municipality, category, department, active);
    }
}
