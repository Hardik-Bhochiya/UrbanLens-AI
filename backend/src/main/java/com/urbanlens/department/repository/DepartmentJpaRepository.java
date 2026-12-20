package com.urbanlens.department.repository;

import com.urbanlens.department.entity.Department;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepartmentJpaRepository extends JpaRepository<Department, UUID> {
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("""
            SELECT d FROM Department d
            WHERE d.municipality.id = :municipalityId AND d.id = :departmentId AND d.active = true
            """)
    Optional<Department> findActiveForShare(@Param("municipalityId") UUID municipalityId,
            @Param("departmentId") UUID departmentId);

    Page<Department> findByMunicipalityId(UUID municipalityId, Pageable pageable);

    Page<Department> findByMunicipalityIdAndActive(UUID municipalityId, boolean active, Pageable pageable);

    Optional<Department> findByIdAndMunicipalityId(UUID id, UUID municipalityId);

    boolean existsByMunicipalityIdAndCode(UUID municipalityId, String code);

    Optional<Department> findByMunicipalityIdAndActiveTrueAndDefaultTriageTrue(UUID municipalityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Department d
            SET d.defaultTriage = false, d.updatedAt = CURRENT_TIMESTAMP, d.version = d.version + 1
            WHERE d.municipality.id = :municipalityId AND d.defaultTriage = true AND d.id <> :excludeId
            """)
    int clearDefaultTriageExcept(@Param("municipalityId") UUID municipalityId, @Param("excludeId") UUID excludeId);
}
