package com.urbanlens.audit.service;

import com.urbanlens.audit.dto.AuditEventResponse;
import com.urbanlens.audit.entity.AuditEvent;
import com.urbanlens.audit.repository.AuditEventJpaRepository;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.RequestCorrelationFilter;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final AuditEventJpaRepository auditEvents;
    private final MunicipalityJpaRepository municipalities;
    private final UserAccountJpaRepository users;

    public AuditService(AuditEventJpaRepository auditEvents, MunicipalityJpaRepository municipalities,
            UserAccountJpaRepository users) {
        this.auditEvents = auditEvents;
        this.municipalities = municipalities;
        this.users = users;
    }

    @Transactional
    public void record(UUID municipalityId, UUID actorUserId, String eventType, String targetType, UUID targetId) {
        var event = new AuditEvent(
                municipalities.getReferenceById(municipalityId),
                actorUserId == null ? null : users.getReferenceById(actorUserId),
                eventType,
                targetType,
                targetId,
                currentCorrelationId());
        auditEvents.save(event);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> list(AuthPrincipal actor, String targetType, UUID targetId,
            int page, int size) {
        var pageable = PageRequest.of(page, size, DEFAULT_SORT);
        var result = (targetType != null && !targetType.isBlank() && targetId != null)
                ? auditEvents.findByMunicipalityIdAndTargetTypeAndTargetId(actor.municipalityId(),
                        targetType.strip(), targetId, pageable)
                : auditEvents.findByMunicipalityId(actor.municipalityId(), pageable);
        return PageResponse.of(result.map(AuditService::toResponse));
    }

    private static AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(
                event.getId(),
                event.getMunicipality().getId(),
                event.getActor() == null ? null : event.getActor().getId(),
                event.getEventType(),
                event.getTargetType(),
                event.getTargetId(),
                event.getCorrelationId(),
                event.getCreatedAt());
    }

    private static UUID currentCorrelationId() {
        String raw = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
