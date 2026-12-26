package com.urbanlens.evidence.repository;

import com.urbanlens.evidence.entity.EvidenceCheck;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvidenceCheckRepository extends JpaRepository<EvidenceCheck, UUID> {
    List<EvidenceCheck> findByImageIdOrderByCreatedAtAscIdAsc(UUID imageId);

    List<EvidenceCheck> findByImageIdInOrderByCreatedAtAscIdAsc(Collection<UUID> imageIds);
}
