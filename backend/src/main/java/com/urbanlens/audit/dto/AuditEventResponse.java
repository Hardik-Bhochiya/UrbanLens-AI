package com.urbanlens.audit.dto;

import java.time.Instant;
import java.util.UUID;

public record AuditEventResponse(UUID id, UUID municipalityId, UUID actorUserId, String eventType,
                                 String targetType, UUID targetId, UUID correlationId, Instant createdAt) {
}
