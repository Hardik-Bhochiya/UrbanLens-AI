package com.urbanlens.evidence.service;

import com.urbanlens.complaint.port.ComplaintEvidencePort;
import com.urbanlens.evidence.entity.ImageState;
import com.urbanlens.evidence.repository.ComplaintImageRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class DatabaseComplaintEvidencePort implements ComplaintEvidencePort {
    private final ComplaintImageRepository images;

    public DatabaseComplaintEvidencePort(ComplaintImageRepository images) {
        this.images = images;
    }

    @Override
    public List<UUID> findAttachedImageIds(UUID complaintId) {
        return images.findIdsByComplaintIdAndState(complaintId, ImageState.AVAILABLE);
    }
}
