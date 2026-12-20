package com.urbanlens.security;

import java.util.UUID;

public record AuthPrincipal(UUID userId, UUID municipalityId, UUID sessionId) {
}
