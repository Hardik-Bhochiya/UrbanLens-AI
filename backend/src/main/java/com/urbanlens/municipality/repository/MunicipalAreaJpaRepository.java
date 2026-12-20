package com.urbanlens.municipality.repository;

import com.urbanlens.municipality.entity.MunicipalArea;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MunicipalAreaJpaRepository extends JpaRepository<MunicipalArea, UUID> {
    Page<MunicipalArea> findByMunicipalityId(UUID municipalityId, Pageable pageable);

    Page<MunicipalArea> findByMunicipalityIdAndActive(UUID municipalityId, boolean active, Pageable pageable);

    Optional<MunicipalArea> findByIdAndMunicipalityId(UUID id, UUID municipalityId);

    boolean existsByMunicipalityIdAndCode(UUID municipalityId, String code);

    @Query(value = """
            INSERT INTO municipal_areas (municipality_id, code, name, boundary, is_active)
            VALUES (:municipalityId, :code, :name, ST_GeomFromText(:wkt, 4326), true)
            RETURNING id
            """, nativeQuery = true)
    UUID insertWithBoundary(@Param("municipalityId") UUID municipalityId, @Param("code") String code,
            @Param("name") String name, @Param("wkt") String wkt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE municipal_areas
            SET boundary = ST_GeomFromText(:wkt, 4326), updated_at = CURRENT_TIMESTAMP, version = version + 1
            WHERE id = :id AND municipality_id = :municipalityId
            """, nativeQuery = true)
    int updateBoundary(@Param("id") UUID id, @Param("municipalityId") UUID municipalityId, @Param("wkt") String wkt);

    @Query(value = """
            SELECT ST_AsText(boundary) FROM municipal_areas
            WHERE id = :id AND municipality_id = :municipalityId
            """, nativeQuery = true)
    Optional<String> findBoundaryWkt(@Param("id") UUID id, @Param("municipalityId") UUID municipalityId);

    @Query(value = """
            SELECT id FROM municipal_areas
            WHERE municipality_id = :municipalityId
              AND is_active = true
              AND ST_Covers(boundary, ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326))
            ORDER BY code ASC, id ASC
            LIMIT 1
            """, nativeQuery = true)
    Optional<UUID> findCoveringActiveWardId(@Param("municipalityId") UUID municipalityId,
            @Param("latitude") double latitude, @Param("longitude") double longitude);
}
