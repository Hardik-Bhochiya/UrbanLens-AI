package com.urbanlens.auth.repository;

import com.urbanlens.auth.entity.AuthRefreshToken;
import com.urbanlens.auth.entity.AuthSession;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
public class AuthSessionRepository {
    private final AuthSessionJpaRepository sessions;
    private final AuthRefreshTokenJpaRepository refreshTokens;
    private final UserAccountJpaRepository users;
    private final MunicipalityJpaRepository municipalities;

    public AuthSessionRepository(AuthSessionJpaRepository sessions, AuthRefreshTokenJpaRepository refreshTokens,
            UserAccountJpaRepository users, MunicipalityJpaRepository municipalities) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.municipalities = municipalities;
    }

    public UUID create(UUID userId, UUID municipalityId, Instant expiresAt) {
        var session = new AuthSession(users.getReferenceById(userId), municipalities.getReferenceById(municipalityId),
                expiresAt);
        return sessions.saveAndFlush(session).getId();
    }

    public void insertRefreshToken(UUID sessionId, byte[] tokenHash) {
        refreshTokens.saveAndFlush(new AuthRefreshToken(sessions.getReferenceById(sessionId), tokenHash));
    }

    public Optional<LockedSession> lockByRefreshToken(byte[] tokenHash) {
        return sessions.findByRefreshTokenHashForUpdate(tokenHash)
                .map(session -> new LockedSession(
                        new AuthPrincipal(session.getUser().getId(), session.getMunicipality().getId(),
                                session.getId()),
                        session.getExpiresAt(),
                        session.getRevokedAt() != null));
    }

    public boolean consumeRefreshToken(UUID sessionId, byte[] tokenHash) {
        return refreshTokens.consume(sessionId, tokenHash) == 1;
    }

    public boolean isActive(AuthPrincipal principal) {
        return sessions.isActive(principal.sessionId(), principal.userId(), principal.municipalityId());
    }

    public void revoke(AuthPrincipal principal) {
        sessions.revoke(principal.sessionId(), principal.userId(), principal.municipalityId());
    }

    public void revokeAll(UUID userId) {
        sessions.revokeAllByUserId(userId);
    }

    public record LockedSession(AuthPrincipal principal, Instant expiresAt, boolean revoked) {
    }
}
