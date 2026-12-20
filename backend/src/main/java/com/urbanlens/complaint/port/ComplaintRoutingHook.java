package com.urbanlens.complaint.port;

import java.util.UUID;

public interface ComplaintRoutingHook {
    void onComplaintSubmitted(UUID municipalityId, UUID complaintId, UUID categoryId);
}
