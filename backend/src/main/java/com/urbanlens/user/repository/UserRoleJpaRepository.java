package com.urbanlens.user.repository;

import com.urbanlens.user.entity.UserRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleJpaRepository extends JpaRepository<UserRole, UUID> {
    @Query("""
            SELECT r.code FROM UserRole ur JOIN ur.role r
            WHERE ur.user.id = :userId AND ur.municipality.id = :municipalityId AND ur.active = true
            """)
    List<String> findActiveRoleCodes(@Param("userId") UUID userId, @Param("municipalityId") UUID municipalityId);

    boolean existsByMunicipalityIdAndUserIdAndRoleCodeAndActiveTrue(UUID municipalityId, UUID userId, String roleCode);
}
