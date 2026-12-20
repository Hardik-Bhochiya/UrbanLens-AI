package com.urbanlens.auth.service;

import com.urbanlens.auth.dto.AuthRequests.Login;
import com.urbanlens.auth.dto.AuthResponses.Tokens;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.security.AccountDetailsService.AccountDetails;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.JwtTokens;
import com.urbanlens.user.UserIdentityRepository;
import com.urbanlens.user.dto.UserProfile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private static final Duration SESSION_TTL = Duration.ofDays(7);
    private static final Pattern REFRESH_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final SecureRandom random = new SecureRandom();
    private final AuthenticationManager passwordAuthenticationManager;
    private final UserIdentityRepository users;
    private final AuthSessionRepository sessions;
    private final JwtTokens jwtTokens;
    private final Clock clock;

    public AuthService(AuthenticationManager passwordAuthenticationManager, UserIdentityRepository users,
            AuthSessionRepository sessions, JwtTokens jwtTokens, Clock clock) {
        this.passwordAuthenticationManager = passwordAuthenticationManager;
        this.users = users;
        this.sessions = sessions;
        this.jwtTokens = jwtTokens;
        this.clock = clock;
    }

    @Transactional
    public Tokens login(Login request) {
        if (!bcryptCompatible(request.password())) {
            throw invalidCredentials();
        }
        var authentication = UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password());
        AccountDetails account;
        try {
            account = (AccountDetails) passwordAuthenticationManager.authenticate(authentication).getPrincipal();
        } catch (BadCredentialsException invalid) {
            throw invalidCredentials();
        }

        UUID municipalityId = users.activeMunicipality(request.municipalityCode())
                .orElseThrow(AuthService::invalidCredentials);
        if (!users.lockActiveAccount(account.userId())
                || users.findActiveMember(account.userId(), municipalityId).isEmpty()) {
            throw invalidCredentials();
        }
        Instant now = currentSecond();
        Instant deadline = now.plus(SESSION_TTL);
        UUID sessionId = sessions.create(account.userId(), municipalityId, deadline);
        return issueTokens(new AuthPrincipal(account.userId(), municipalityId, sessionId), now, deadline);
    }

    @Transactional
    public Optional<Tokens> refresh(String refreshToken) {
        if (!REFRESH_FORMAT.matcher(refreshToken).matches()) {
            return Optional.empty();
        }
        byte[] hash = hashRefreshToken(refreshToken);
        var session = sessions.lockByRefreshToken(hash).orElse(null);
        Instant now = currentSecond();
        if (session == null || session.revoked() || !now.isBefore(session.expiresAt())) {
            return Optional.empty();
        }
        var principal = session.principal();
        if (!sessions.consumeRefreshToken(principal.sessionId(), hash)
                || users.findActiveMember(principal.userId(), principal.municipalityId()).isEmpty()) {
            sessions.revoke(principal);
            // Return rather than throw: replay revocation must commit before the controller sends 401.
            return Optional.empty();
        }
        return Optional.of(issueTokens(principal, now, session.expiresAt()));
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public UserProfile me(AuthPrincipal actor) {
        return users.findActiveMember(actor.userId(), actor.municipalityId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED));
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional
    public void logout(AuthPrincipal actor) {
        sessions.revoke(actor);
    }

    static boolean bcryptCompatible(String password) {
        return password.indexOf(0) < 0 && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private Tokens issueTokens(AuthPrincipal principal, Instant now, Instant sessionDeadline) {
        byte[] entropy = new byte[32];
        random.nextBytes(entropy);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(entropy);
        sessions.insertRefreshToken(principal.sessionId(), hashRefreshToken(refreshToken));

        Instant expiresAt = now.plus(JwtTokens.ACCESS_TTL);
        if (sessionDeadline.isBefore(expiresAt)) {
            expiresAt = sessionDeadline;
        }
        return new Tokens(jwtTokens.issue(principal, now, expiresAt), refreshToken, "Bearer",
                Duration.between(now, expiresAt).toSeconds());
    }

    private Instant currentSecond() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static byte[] hashRefreshToken(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS);
    }
}
