package com.urbanlens.auth.repository;

import com.urbanlens.auth.entity.AuthRefreshToken;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthRefreshTokenJpaRepository extends JpaRepository<AuthRefreshToken, UUID> {
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE AuthRefreshToken t SET t.usedAt = CURRENT_TIMESTAMP
            WHERE t.session.id = :sessionId AND t.tokenHash = :tokenHash AND t.usedAt IS NULL
            """)
    int consume(@Param("sessionId") UUID sessionId, @Param("tokenHash") byte[] tokenHash);
}
