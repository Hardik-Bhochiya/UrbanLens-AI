package com.urbanlens.location.service;

import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.location.client.GeocodingClient;
import com.urbanlens.location.client.GeocodingClient.GeocodingResult;
import com.urbanlens.location.config.LocationProperties;
import com.urbanlens.location.dto.LocationDtos.GeocodeResponse;
import com.urbanlens.location.dto.LocationDtos.JurisdictionValidation;
import com.urbanlens.location.dto.LocationDtos.LocationInconsistency;
import com.urbanlens.location.dto.LocationDtos.NearbySearchResponse;
import com.urbanlens.location.dto.LocationDtos.ValidateLocationRequest;
import com.urbanlens.location.dto.LocationDtos.ValidateLocationResponse;
import com.urbanlens.location.dto.LocationDtos.WardBoundaryResponse;
import com.urbanlens.location.entity.LocationSource;
import com.urbanlens.location.repository.SpatialRepository;
import com.urbanlens.security.AuthPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocationService {
    private static final String GOOGLE_ATTRIBUTION = "Map data © Google";

    private final GeocodingClient geocoding;
    private final JurisdictionService jurisdiction;
    private final SpatialRepository spatial;
    private final LocationProperties properties;

    public LocationService(GeocodingClient geocoding, JurisdictionService jurisdiction,
            SpatialRepository spatial, LocationProperties properties) {
        this.geocoding = geocoding;
        this.jurisdiction = jurisdiction;
        this.spatial = spatial;
        this.properties = properties;
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public GeocodeResponse forwardGeocode(AuthPrincipal actor, String rawAddress) {
        String address = rawAddress == null ? "" : rawAddress.strip();
        if (address.isEmpty()) {
            throw validationFailed("address", "NotBlank");
        }
        GeocodingResult result = geocoding.forwardGeocode(address);
        JurisdictionValidation validation = null;
        if (result.found() && result.latitude() != null && result.longitude() != null) {
            validation = jurisdiction.validatePoint(actor.municipalityId(), result.latitude(), result.longitude());
        }
        return toGeocodeResponse(result, validation);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public GeocodeResponse reverseGeocode(AuthPrincipal actor, double latitude, double longitude) {
        validateCoordinates(latitude, longitude);
        GeocodingResult result = geocoding.reverseGeocode(latitude, longitude);
        JurisdictionValidation validation = jurisdiction.validatePoint(actor.municipalityId(), latitude, longitude);
        return toGeocodeResponse(result, validation);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public ValidateLocationResponse validateLocation(AuthPrincipal actor, ValidateLocationRequest request) {
        validateCoordinates(request.latitude(), request.longitude());
        if ((request.referenceLatitude() == null) != (request.referenceLongitude() == null)) {
            throw validationFailed(request.referenceLatitude() == null ? "referenceLatitude" : "referenceLongitude",
                    "NotNull");
        }
        if (request.referenceLatitude() != null) {
            validateCoordinates(request.referenceLatitude(), request.referenceLongitude());
        }

        JurisdictionValidation validation = jurisdiction.validatePoint(
                actor.municipalityId(), request.latitude(), request.longitude());
        LocationInconsistency consistency = jurisdiction.detectLocationInconsistency(
                request.latitude(), request.longitude(),
                request.referenceLatitude(), request.referenceLongitude(),
                properties.gpsInconsistencyDistanceMeters());
        LocationSource source = request.locationSource() == null
                ? LocationSource.MANUAL_PIN : request.locationSource();

        return new ValidateLocationResponse(
                request.latitude(), request.longitude(), request.accuracyMeters(),
                source, validation, consistency);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public List<WardBoundaryResponse> listWards(AuthPrincipal actor, UUID municipalityId) {
        if (!actor.municipalityId().equals(municipalityId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
        }
        return jurisdiction.listActiveWards(municipalityId);
    }

    @PreAuthorize("hasAnyRole('OFFICER', 'CMO', 'ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public NearbySearchResponse findNearby(AuthPrincipal actor, double latitude, double longitude,
            Double requestedRadiusMeters, int limit) {
        validateCoordinates(latitude, longitude);
        double radius = requestedRadiusMeters == null
                ? properties.defaultNearbyRadiusMeters()
                : Math.min(Math.max(requestedRadiusMeters, 1.0), properties.maxNearbyRadiusMeters());
        int clampedLimit = Math.min(Math.max(limit, 1), 100);
        return new NearbySearchResponse(
                latitude,
                longitude,
                radius,
                spatial.findNearbyComplaints(actor.municipalityId(), latitude, longitude, radius, clampedLimit),
                spatial.findNearbyIncidents(actor.municipalityId(), latitude, longitude, radius, clampedLimit));
    }

    static void validateCoordinates(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || latitude < -90.0 || latitude > 90.0) {
            throw validationFailed("latitude", "Range");
        }
        if (!Double.isFinite(longitude) || longitude < -180.0 || longitude > 180.0) {
            throw validationFailed("longitude", "Range");
        }
    }

    private static GeocodeResponse toGeocodeResponse(GeocodingResult result, JurisdictionValidation validation) {
        return new GeocodeResponse(
                result.available(),
                result.quotaExceeded(),
                result.found(),
                true,
                result.latitude(),
                result.longitude(),
                result.address(),
                result.providerStatus(),
                result.found() ? GOOGLE_ATTRIBUTION : null,
                result.message(),
                validation);
    }

    private static ApiException validationFailed(String field, String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                List.of(new ValidationIssue(field, code)));
    }
}
