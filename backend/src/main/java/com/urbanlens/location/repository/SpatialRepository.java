package com.urbanlens.location.repository;

import com.urbanlens.location.dto.LocationDtos.NearbyComplaintItem;
import com.urbanlens.location.dto.LocationDtos.NearbyIncidentItem;
import com.urbanlens.location.dto.LocationDtos.WardBoundaryResponse;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SpatialRepository {
    private final JdbcTemplate jdbc;

    public SpatialRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isPostGisAvailable() {
        Integer srid = jdbc.queryForObject(
                "SELECT ST_SRID(ST_SetSRID(ST_MakePoint(72.85, 18.96), 4326))", Integer.class);
        return srid != null && srid == 4326;
    }

    public boolean isWithinMunicipality(UUID municipalityId, double latitude, double longitude) {
        Boolean covered = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM municipalities m
                    WHERE m.id = ? AND m.is_active = true
                      AND ST_Covers(m.boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                )
                """, Boolean.class, municipalityId, longitude, latitude);
        return Boolean.TRUE.equals(covered);
    }

    public Optional<WardBoundaryResponse> findCoveringWard(UUID municipalityId, double latitude, double longitude) {
        return jdbc.query("""
                SELECT id, municipality_id, code, name, is_active, ST_AsText(boundary) AS boundary_wkt
                FROM municipal_areas
                WHERE municipality_id = ?
                  AND is_active = true
                  AND ST_Covers(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                ORDER BY code ASC, id ASC
                LIMIT 1
                """,
                (rs, row) -> new WardBoundaryResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("municipality_id", UUID.class),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBoolean("is_active"),
                        rs.getString("boundary_wkt")),
                municipalityId, longitude, latitude).stream().findFirst();
    }

    public double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        Double distance = jdbc.queryForObject("""
                SELECT ST_Distance(
                    ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,
                    ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography
                )
                """, Double.class, lon1, lat1, lon2, lat2);
        return distance == null ? 0.0 : distance;
    }

    public List<WardBoundaryResponse> listActiveWards(UUID municipalityId) {
        return jdbc.query("""
                SELECT id, municipality_id, code, name, is_active, ST_AsText(boundary) AS boundary_wkt
                FROM municipal_areas
                WHERE municipality_id = ? AND is_active = true
                ORDER BY code ASC, id ASC
                """,
                (rs, row) -> new WardBoundaryResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("municipality_id", UUID.class),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBoolean("is_active"),
                        rs.getString("boundary_wkt")),
                municipalityId);
    }

    public List<NearbyComplaintItem> findNearbyComplaints(UUID municipalityId, double latitude, double longitude,
            double radiusMeters, int limit) {
        return jdbc.query("""
                SELECT c.id, c.reference_number, c.category_id, c.title, c.status,
                       c.latitude, c.longitude,
                       ST_Distance(c.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_meters,
                       c.created_at
                FROM complaints c
                WHERE c.municipality_id = ?
                  AND c.status <> 'DRAFT'
                  AND c.location IS NOT NULL
                  AND ST_DWithin(c.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
                ORDER BY distance_meters ASC, c.created_at DESC
                LIMIT ?
                """,
                (rs, row) -> {
                    Timestamp ts = rs.getTimestamp("created_at");
                    return new NearbyComplaintItem(
                            rs.getObject("id", UUID.class),
                            rs.getString("reference_number"),
                            rs.getObject("category_id", UUID.class),
                            rs.getString("title"),
                            rs.getString("status"),
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            rs.getDouble("distance_meters"),
                            ts == null ? null : ts.toInstant());
                },
                longitude, latitude, municipalityId, longitude, latitude, radiusMeters, limit);
    }

    public List<NearbyIncidentItem> findNearbyIncidents(UUID municipalityId, double latitude, double longitude,
            double radiusMeters, int limit) {
        return jdbc.query("""
                SELECT i.id, i.category_id, i.title, i.status,
                       i.latitude, i.longitude,
                       ST_Distance(i.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_meters,
                       i.created_at
                FROM incidents i
                WHERE i.municipality_id = ?
                  AND ST_DWithin(i.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
                ORDER BY distance_meters ASC, i.created_at DESC
                LIMIT ?
                """,
                (rs, row) -> {
                    Timestamp ts = rs.getTimestamp("created_at");
                    return new NearbyIncidentItem(
                            rs.getObject("id", UUID.class),
                            rs.getObject("category_id", UUID.class),
                            rs.getString("title"),
                            rs.getString("status"),
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            rs.getDouble("distance_meters"),
                            ts == null ? null : ts.toInstant());
                },
                longitude, latitude, municipalityId, longitude, latitude, radiusMeters, limit);
    }
}
