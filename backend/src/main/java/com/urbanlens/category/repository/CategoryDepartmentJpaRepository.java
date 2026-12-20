package com.urbanlens.category.repository;

import com.urbanlens.category.entity.CategoryDepartment;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryDepartmentJpaRepository extends JpaRepository<CategoryDepartment, UUID> {
    @EntityGraph(attributePaths = {"category", "department"})
    Page<CategoryDepartment> findByMunicipalityId(UUID municipalityId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "department"})
    Page<CategoryDepartment> findByMunicipalityIdAndActive(UUID municipalityId, boolean active, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "department"})
    Page<CategoryDepartment> findByMunicipalityIdAndCategoryId(UUID municipalityId, UUID categoryId,
            Pageable pageable);

    @EntityGraph(attributePaths = {"category", "department"})
    Page<CategoryDepartment> findByMunicipalityIdAndCategoryIdAndActive(UUID municipalityId, UUID categoryId,
            boolean active, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "department"})
    Optional<CategoryDepartment> findByIdAndMunicipalityId(UUID id, UUID municipalityId);

    boolean existsByMunicipalityIdAndCategoryIdAndDepartmentId(UUID municipalityId, UUID categoryId,
            UUID departmentId);

    @EntityGraph(attributePaths = {"category", "department"})
    @Query("""
            SELECT cd FROM CategoryDepartment cd
            WHERE cd.municipality.id = :municipalityId
              AND cd.category.id = :categoryId
              AND cd.active = true
              AND cd.primary = true
              AND cd.category.active = true
              AND cd.department.active = true
            """)
    Optional<CategoryDepartment> findActivePrimaryRoute(@Param("municipalityId") UUID municipalityId,
            @Param("categoryId") UUID categoryId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE CategoryDepartment cd
            SET cd.primary = false, cd.updatedAt = CURRENT_TIMESTAMP, cd.version = cd.version + 1
            WHERE cd.municipality.id = :municipalityId
              AND cd.category.id = :categoryId
              AND cd.primary = true
              AND cd.active = true
              AND cd.id <> :excludeId
            """)
    int clearActivePrimaryRouteExcept(@Param("municipalityId") UUID municipalityId,
            @Param("categoryId") UUID categoryId, @Param("excludeId") UUID excludeId);
}
