package com.urbanlens.user.repository;

import com.urbanlens.user.entity.UserAccount;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountJpaRepository extends JpaRepository<UserAccount, UUID> {
    Optional<UserAccount> findByEmailAndStatusAndPasswordHashIsNotNull(String email, String status);

    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT u FROM UserAccount u WHERE u.id = :userId AND u.status = 'active' AND u.passwordHash IS NOT NULL")
    Optional<UserAccount> findActiveWithPasswordForShare(@Param("userId") UUID userId);

    @Query("""
            SELECT new com.urbanlens.user.repository.UserAccountJpaRepository$ActiveMemberHeader(
                u.id, u.email, u.displayName, m.id, m.code)
            FROM UserAccount u, Municipality m
            WHERE u.id = :userId AND u.status = 'active' AND m.id = :municipalityId AND m.active = true
            """)
    Optional<ActiveMemberHeader> findActiveMemberHeader(@Param("userId") UUID userId,
            @Param("municipalityId") UUID municipalityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE UserAccount u
            SET u.status = :status, u.updatedAt = CURRENT_TIMESTAMP, u.version = u.version + 1
            WHERE u.id = :targetId AND u.id <> :adminId
              AND EXISTS (
                  SELECT 1 FROM UserRole ur JOIN ur.role r
                  WHERE ur.user.id = u.id AND ur.municipality.id = :municipalityId
                    AND ur.active = true AND r.code IN ('citizen', 'department_officer', 'municipal_admin'))
              AND NOT EXISTS (
                  SELECT 1 FROM UserRole ur JOIN ur.role r
                  WHERE ur.user.id = u.id AND (ur.municipality.id <> :municipalityId OR r.code = 'admin'))
            """)
    int changeManagedStatus(@Param("municipalityId") UUID municipalityId, @Param("adminId") UUID adminId,
            @Param("targetId") UUID targetId, @Param("status") String status);

    record ActiveMemberHeader(UUID userId, String email, String displayName, UUID municipalityId,
                              String municipalityCode) {
    }
}
