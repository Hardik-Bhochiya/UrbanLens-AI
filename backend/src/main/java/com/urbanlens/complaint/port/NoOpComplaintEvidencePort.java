package com.urbanlens.complaint.port;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class NoOpComplaintEvidencePort implements ComplaintEvidencePort {
    @Override
    public List<UUID> findAttachedImageIds(UUID complaintId) {
        // Integration point for future private object-storage complaint image metadata.
        return List.of();
    }
}
