package com.urbanlens.location.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.urbanlens.location.client.GeocodingClient.StructuredAddress;
import com.urbanlens.location.entity.LocationSource;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LocationDtos {
    private LocationDtos() {
    }

    public record GeocodeRequest(@NotBlank @Size(max = 300) String address) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected geocode field");
        }
    }

    public record ReverseGeocodeRequest(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected reverse-geocode field");
        }
    }

    public record ValidateLocationRequest(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @DecimalMin("0.0") Double accuracyMeters,
            LocationSource locationSource,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double referenceLatitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double referenceLongitude) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected location validation field");
        }
    }

    public record GeocodeResponse(
            boolean available,
            boolean quotaExceeded,
            boolean found,
            boolean manualFallbackAllowed,
            Double latitude,
            Double longitude,
            StructuredAddress address,
            String providerStatus,
            String attribution,
            String message,
            JurisdictionValidation jurisdiction) {
    }

    public record JurisdictionValidation(
            boolean withinMunicipality,
            UUID wardId,
            String wardCode,
            String wardName,
            boolean needsLocationReview,
            String reason) {
    }

    public record LocationInconsistency(
            boolean checked,
            boolean inconsistent,
            Double distanceMeters,
            double thresholdMeters,
            String reason) {
    }

    public record ValidateLocationResponse(
            double latitude,
            double longitude,
            Double accuracyMeters,
            LocationSource locationSource,
            JurisdictionValidation jurisdiction,
            LocationInconsistency consistencyCheck) {
    }

    public record WardBoundaryResponse(
            UUID id,
            UUID municipalityId,
            String code,
            String name,
            boolean active,
            String boundaryWkt) {
    }

    public record NearbyComplaintItem(
            UUID id,
            String referenceNumber,
            UUID categoryId,
            String title,
            String status,
            double latitude,
            double longitude,
            double distanceMeters,
            Instant createdAt) {
    }

    public record NearbyIncidentItem(
            UUID id,
            UUID categoryId,
            String title,
            String status,
            double latitude,
            double longitude,
            double distanceMeters,
            Instant createdAt) {
    }

    public record NearbySearchResponse(
            double latitude,
            double longitude,
            double radiusMeters,
            List<NearbyComplaintItem> complaints,
            List<NearbyIncidentItem> incidents) {
    }
}
