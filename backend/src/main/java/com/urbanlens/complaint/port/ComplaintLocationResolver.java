package com.urbanlens.complaint.port;

import java.util.UUID;

public interface ComplaintLocationResolver {
    LocationResolution resolve(UUID municipalityId, double latitude, double longitude);

    record LocationResolution(boolean withinMunicipality, UUID wardId) {
    }
}
