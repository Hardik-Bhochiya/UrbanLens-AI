package com.urbanlens.complaint.port;

import java.util.UUID;

public interface ComplaintAnalysisHook {
    void onComplaintSubmitted(UUID complaintId, UUID municipalityId, UUID categoryId);
}
