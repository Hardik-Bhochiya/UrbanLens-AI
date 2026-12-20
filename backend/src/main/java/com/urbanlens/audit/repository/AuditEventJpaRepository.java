package com.urbanlens.audit.repository;

import com.urbanlens.audit.entity.AuditEvent;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventJpaRepository extends JpaRepository<AuditEvent, UUID> {
    Page<AuditEvent> findByMunicipalityId(UUID municipalityId, Pageable pageable);

    Page<AuditEvent> findByMunicipalityIdAndTargetTypeAndTargetId(UUID municipalityId, String targetType,
            UUID targetId, Pageable pageable);
}
