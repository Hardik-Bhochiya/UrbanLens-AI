package com.urbanlens.auth.dto;

public final class AuthResponses {
    private AuthResponses() {
    }

    public record Tokens(String accessToken, String refreshToken, String tokenType, long expiresIn) {
        @Override
        public String toString() {
            return "Tokens[redacted]";
        }
    }
}
