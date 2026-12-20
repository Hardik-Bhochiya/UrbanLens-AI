package com.urbanlens.category.repository;

import com.urbanlens.category.entity.Category;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryJpaRepository extends JpaRepository<Category, UUID> {
    Page<Category> findByMunicipalityId(UUID municipalityId, Pageable pageable);

    Page<Category> findByMunicipalityIdAndActive(UUID municipalityId, boolean active, Pageable pageable);

    Optional<Category> findByIdAndMunicipalityId(UUID id, UUID municipalityId);

    Optional<Category> findByIdAndMunicipalityIdAndActiveTrue(UUID id, UUID municipalityId);

    boolean existsByMunicipalityIdAndCode(UUID municipalityId, String code);
}
