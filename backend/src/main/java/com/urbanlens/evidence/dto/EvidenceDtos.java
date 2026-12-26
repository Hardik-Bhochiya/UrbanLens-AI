package com.urbanlens.evidence.dto;

import com.urbanlens.evidence.entity.EvidenceOutcome;
import com.urbanlens.evidence.entity.EvidenceReasonCode;
import com.urbanlens.evidence.entity.ImageState;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class EvidenceDtos {
    private EvidenceDtos() {
    }

    public record EvidenceCheckResponse(
            UUID id,
            String checkType,
            EvidenceOutcome outcome,
            EvidenceReasonCode reasonCode,
            String details,
            Instant createdAt) {
    }

    public record ComplaintImageResponse(
            UUID id,
            UUID complaintId,
            UUID uploadedByUserId,
            String originalFilename,
            String objectKey,
            String mediaType,
            long byteSize,
            String sha256Hex,
            int widthPx,
            int heightPx,
            boolean exifPresent,
            Instant exifCapturedAt,
            Double exifLatitude,
            Double exifLongitude,
            ImageState state,
            List<EvidenceCheckResponse> evidenceChecks,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record ImageAccessUrlResponse(
            UUID imageId,
            String url,
            Instant expiresAt,
            String mediaType) {
    }
}
