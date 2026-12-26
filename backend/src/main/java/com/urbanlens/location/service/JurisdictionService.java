package com.urbanlens.location.service;

import com.urbanlens.location.dto.LocationDtos.JurisdictionValidation;
import com.urbanlens.location.dto.LocationDtos.LocationInconsistency;
import com.urbanlens.location.dto.LocationDtos.WardBoundaryResponse;
import com.urbanlens.location.repository.SpatialRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JurisdictionService {
    private final SpatialRepository spatial;

    public JurisdictionService(SpatialRepository spatial) {
        this.spatial = spatial;
    }

    @Transactional(readOnly = true)
    public JurisdictionValidation validatePoint(UUID municipalityId, double latitude, double longitude) {
        boolean within = spatial.isWithinMunicipality(municipalityId, latitude, longitude);
        if (!within) {
            return new JurisdictionValidation(
                    false, null, null, null, true,
                    "Reported coordinates fall outside the configured municipality boundary; flagged for review");
        }
        Optional<WardBoundaryResponse> ward = spatial.findCoveringWard(municipalityId, latitude, longitude);
        if (ward.isPresent()) {
            var w = ward.get();
            return new JurisdictionValidation(true, w.id(), w.code(), w.name(), false, null);
        }
        return new JurisdictionValidation(
                true, null, null, null, false,
                "Location is within the municipality boundary; no active ward polygon covers this point");
    }

    @Transactional(readOnly = true)
    public double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        return spatial.distanceMeters(lat1, lon1, lat2, lon2);
    }

    @Transactional(readOnly = true)
    public LocationInconsistency detectLocationInconsistency(double reportedLat, double reportedLon,
            Double referenceLat, Double referenceLon, double thresholdMeters) {
        if (referenceLat == null || referenceLon == null) {
            return new LocationInconsistency(false, false, null, thresholdMeters, null);
        }
        double distance = spatial.distanceMeters(reportedLat, reportedLon, referenceLat, referenceLon);
        boolean inconsistent = distance > thresholdMeters;
        String reason = inconsistent
                ? "Distance of " + Math.round(distance) + "m exceeds advisory threshold of "
                        + Math.round(thresholdMeters) + "m (review indicator only)"
                : null;
        return new LocationInconsistency(true, inconsistent, distance, thresholdMeters, reason);
    }

    @Transactional(readOnly = true)
    public List<WardBoundaryResponse> listActiveWards(UUID municipalityId) {
        return spatial.listActiveWards(municipalityId);
    }
}
