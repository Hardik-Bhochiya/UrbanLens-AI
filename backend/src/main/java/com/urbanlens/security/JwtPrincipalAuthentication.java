package com.urbanlens.security;

import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.user.UserIdentityRepository;
import java.util.UUID;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

@Component
public class JwtPrincipalAuthentication {
    private final AuthSessionRepository sessions;
    private final UserIdentityRepository users;

    public JwtPrincipalAuthentication(AuthSessionRepository sessions, UserIdentityRepository users) {
        this.sessions = sessions;
        this.users = users;
    }

    public AbstractAuthenticationToken authenticate(Jwt jwt) {
        AuthPrincipal principal = new AuthPrincipal(parseUuid(jwt.getSubject()), parseUuid(jwt.getClaimAsString("mid")),
                parseUuid(jwt.getClaimAsString("sid")));
        if (!sessions.isActive(principal)) {
            throw invalidToken();
        }
        var profile = users.findActiveMember(principal.userId(), principal.municipalityId())
                .orElseThrow(JwtPrincipalAuthentication::invalidToken);
        var authorities = profile.roles().stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities);
    }

    private static UUID parseUuid(String claim) {
        if (claim == null) {
            throw invalidToken();
        }
        try {
            return UUID.fromString(claim);
        } catch (IllegalArgumentException invalid) {
            throw invalidToken();
        }
    }

    private static InvalidBearerTokenException invalidToken() {
        return new InvalidBearerTokenException("Access token session or membership is not active");
    }
}
