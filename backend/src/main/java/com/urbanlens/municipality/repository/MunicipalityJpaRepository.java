package com.urbanlens.municipality.repository;

import com.urbanlens.municipality.entity.Municipality;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MunicipalityJpaRepository extends JpaRepository<Municipality, UUID> {
    Optional<Municipality> findByCodeAndActiveTrue(String code);

    List<Municipality> findAllByActiveTrue();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Municipality m WHERE m.id = :id")
    Optional<Municipality> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = "SELECT ST_AsText(boundary) FROM municipalities WHERE id = :id", nativeQuery = true)
    Optional<String> findBoundaryWkt(@Param("id") UUID id);

    @Query(value = """
            SELECT CASE
                WHEN ST_GeometryType(g) = 'ST_MultiPolygon'
                     AND NOT ST_IsEmpty(g)
                     AND ST_IsValid(g)
                     AND ST_XMin(g) >= -180 AND ST_XMax(g) <= 180
                     AND ST_YMin(g) >= -90 AND ST_YMax(g) <= 90
                THEN true ELSE false END
            FROM (SELECT ST_GeomFromText(:wkt, 4326) AS g) parsed
            """, nativeQuery = true)
    boolean isValidMultiPolygonWkt(@Param("wkt") String wkt);

    @Query(value = """
            SELECT ST_Covers(m.boundary, ST_GeomFromText(:wkt, 4326))
            FROM municipalities m
            WHERE m.id = :municipalityId
            """, nativeQuery = true)
    boolean municipalityCoversWkt(@Param("municipalityId") UUID municipalityId, @Param("wkt") String wkt);

    @Query(value = """
            SELECT ST_Covers(m.boundary, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
            FROM municipalities m
            WHERE m.id = :municipalityId AND m.is_active = true
            """, nativeQuery = true)
    boolean municipalityCoversPoint(@Param("municipalityId") UUID municipalityId,
            @Param("latitude") double latitude, @Param("longitude") double longitude);

    @Query(value = """
            SELECT NOT EXISTS (
                SELECT 1 FROM municipal_areas a
                WHERE a.municipality_id = :municipalityId
                  AND a.is_active = true
                  AND NOT ST_Covers(ST_GeomFromText(:wkt, 4326), a.boundary)
            )
            """, nativeQuery = true)
    boolean boundaryCoversAllActiveWards(@Param("municipalityId") UUID municipalityId, @Param("wkt") String wkt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE municipalities
            SET boundary = ST_GeomFromText(:wkt, 4326), updated_at = CURRENT_TIMESTAMP, version = version + 1
            WHERE id = :id
            """, nativeQuery = true)
    int updateBoundary(@Param("id") UUID id, @Param("wkt") String wkt);
}
