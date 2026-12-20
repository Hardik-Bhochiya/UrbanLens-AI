package com.urbanlens.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class AuthenticationConfig {
    static final String AUDIENCE = "urbanlens-api";

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    AuthenticationManager passwordAuthenticationManager(AccountDetailsService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    Clock authClock() {
        return Clock.systemUTC();
    }

    @Bean
    SecretKey jwtSigningKey(@Value("${urbanlens.auth.secret}") String configured,
            @Value("${urbanlens.auth.require-secret:true}") boolean required) {
        byte[] key;
        if (configured.isBlank() && !required) {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
        } else {
            try {
                key = Base64.getDecoder().decode(configured);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("JWT_SECRET must be standard Base64");
            }
            if (key.length < 32) {
                throw new IllegalArgumentException("JWT_SECRET must contain at least 32 bytes of random key material");
            }
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSigningKey, Clock authClock,
            @Value("${urbanlens.auth.issuer}") String issuer) {
        URI issuerUri = URI.create(issuer);
        if (!"https".equals(issuerUri.getScheme()) || issuerUri.getHost() == null
                || issuerUri.getQuery() != null || issuerUri.getFragment() != null || issuerUri.getUserInfo() != null) {
            throw new IllegalArgumentException("JWT_ISSUER must be an HTTPS issuer identifier");
        }
        var decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamp = new JwtTimestampValidator(Duration.ZERO);
        timestamp.setClock(authClock);
        OAuth2TokenValidator<Jwt> requiredClaims = jwt -> {
            if (jwt.getExpiresAt() == null || !authClock.instant().isBefore(jwt.getExpiresAt())
                    || jwt.getAudience() == null || !jwt.getAudience().contains(AUDIENCE)) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
            }
            return OAuth2TokenValidatorResult.success();
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                timestamp, new JwtIssuerValidator(issuer), requiredClaims));
        return decoder;
    }
}
