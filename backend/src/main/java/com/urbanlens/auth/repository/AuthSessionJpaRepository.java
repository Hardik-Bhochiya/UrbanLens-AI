package com.urbanlens.auth.repository;

import com.urbanlens.auth.entity.AuthSession;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionJpaRepository extends JpaRepository<AuthSession, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM AuthSession s
            WHERE s.id = (SELECT t.session.id FROM AuthRefreshToken t WHERE t.tokenHash = :tokenHash)
            """)
    Optional<AuthSession> findByRefreshTokenHashForUpdate(@Param("tokenHash") byte[] tokenHash);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM AuthSession s
            WHERE s.id = :sessionId AND s.user.id = :userId AND s.municipality.id = :municipalityId
              AND s.revokedAt IS NULL AND s.expiresAt > CURRENT_TIMESTAMP
            """)
    boolean isActive(@Param("sessionId") UUID sessionId, @Param("userId") UUID userId,
            @Param("municipalityId") UUID municipalityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE AuthSession s SET s.revokedAt = CURRENT_TIMESTAMP
            WHERE s.id = :sessionId AND s.user.id = :userId AND s.municipality.id = :municipalityId
              AND s.revokedAt IS NULL
            """)
    int revoke(@Param("sessionId") UUID sessionId, @Param("userId") UUID userId,
            @Param("municipalityId") UUID municipalityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AuthSession s SET s.revokedAt = CURRENT_TIMESTAMP WHERE s.user.id = :userId AND s.revokedAt IS NULL")
    int revokeAllByUserId(@Param("userId") UUID userId);
}
