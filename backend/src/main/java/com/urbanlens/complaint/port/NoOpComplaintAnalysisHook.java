package com.urbanlens.complaint.port;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class NoOpComplaintAnalysisHook implements ComplaintAnalysisHook {
    @Override
    public void onComplaintSubmitted(UUID complaintId, UUID municipalityId, UUID categoryId) {
        // Integration point for future asynchronous AI classification, duplicate detection, and priority scoring.
    }
}
