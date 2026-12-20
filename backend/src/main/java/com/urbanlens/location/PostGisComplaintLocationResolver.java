package com.urbanlens.location;

import com.urbanlens.complaint.port.ComplaintLocationResolver;
import com.urbanlens.municipality.repository.MunicipalAreaJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PostGisComplaintLocationResolver implements ComplaintLocationResolver {
    private final MunicipalityJpaRepository municipalities;
    private final MunicipalAreaJpaRepository wards;

    public PostGisComplaintLocationResolver(MunicipalityJpaRepository municipalities,
            MunicipalAreaJpaRepository wards) {
        this.municipalities = municipalities;
        this.wards = wards;
    }

    @Override
    public LocationResolution resolve(UUID municipalityId, double latitude, double longitude) {
        boolean covered = municipalities.municipalityCoversPoint(municipalityId, latitude, longitude);
        if (!covered) {
            return new LocationResolution(false, null);
        }
        UUID wardId = wards.findCoveringActiveWardId(municipalityId, latitude, longitude).orElse(null);
        return new LocationResolution(true, wardId);
    }
}
