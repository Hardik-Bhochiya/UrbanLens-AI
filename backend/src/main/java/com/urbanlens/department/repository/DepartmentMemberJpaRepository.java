package com.urbanlens.department.repository;

import com.urbanlens.department.entity.DepartmentMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepartmentMemberJpaRepository extends JpaRepository<DepartmentMember, UUID> {
    @Query("""
            SELECT d.id FROM DepartmentMember dm JOIN dm.department d
            WHERE dm.user.id = :userId AND dm.active = true
              AND d.municipality.id = :municipalityId AND d.active = true
            """)
    List<UUID> findActiveDepartmentIds(@Param("userId") UUID userId, @Param("municipalityId") UUID municipalityId);

    @EntityGraph(attributePaths = {"user", "department"})
    Page<DepartmentMember> findByDepartmentIdAndDepartmentMunicipalityId(UUID departmentId, UUID municipalityId,
            Pageable pageable);

    @EntityGraph(attributePaths = {"user", "department"})
    Page<DepartmentMember> findByDepartmentIdAndDepartmentMunicipalityIdAndActive(UUID departmentId,
            UUID municipalityId, boolean active, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<DepartmentMember> findByIdAndDepartmentIdAndDepartmentMunicipalityId(UUID memberId, UUID departmentId,
            UUID municipalityId);

    boolean existsByDepartmentIdAndUserId(UUID departmentId, UUID userId);
}
