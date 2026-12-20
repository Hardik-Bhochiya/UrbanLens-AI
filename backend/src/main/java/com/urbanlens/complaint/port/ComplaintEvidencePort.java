package com.urbanlens.complaint.port;

import java.util.List;
import java.util.UUID;

public interface ComplaintEvidencePort {
    List<UUID> findAttachedImageIds(UUID complaintId);
}
