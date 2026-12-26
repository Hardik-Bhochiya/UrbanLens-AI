package com.urbanlens.complaint.port;

import java.util.List;
import java.util.UUID;

public class NoOpComplaintEvidencePort implements ComplaintEvidencePort {
    @Override
    public List<UUID> findAttachedImageIds(UUID complaintId) {
        return List.of();
    }
}
