package com.urbanlens.location.controller;

import com.urbanlens.common.ApiResponse;
import com.urbanlens.location.dto.LocationDtos.GeocodeRequest;
import com.urbanlens.location.dto.LocationDtos.GeocodeResponse;
import com.urbanlens.location.dto.LocationDtos.NearbySearchResponse;
import com.urbanlens.location.dto.LocationDtos.ReverseGeocodeRequest;
import com.urbanlens.location.dto.LocationDtos.ValidateLocationRequest;
import com.urbanlens.location.dto.LocationDtos.ValidateLocationResponse;
import com.urbanlens.location.dto.LocationDtos.WardBoundaryResponse;
import com.urbanlens.location.service.LocationService;
import com.urbanlens.security.AuthPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class LocationController {
    private final LocationService locations;

    public LocationController(LocationService locations) {
        this.locations = locations;
    }

    @PostMapping("/locations/geocode")
    ApiResponse<GeocodeResponse> geocode(
            @AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody GeocodeRequest request) {
        return ApiResponse.ok(locations.forwardGeocode(actor, request.address()));
    }

    @PostMapping("/locations/reverse-geocode")
    ApiResponse<GeocodeResponse> reverseGeocode(
            @AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody ReverseGeocodeRequest request) {
        return ApiResponse.ok(locations.reverseGeocode(actor, request.latitude(), request.longitude()));
    }

    @PostMapping("/locations/validate")
    ApiResponse<ValidateLocationResponse> validateLocation(
            @AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody ValidateLocationRequest request) {
        return ApiResponse.ok(locations.validateLocation(actor, request));
    }

    @GetMapping("/municipalities/{id}/wards")
    ApiResponse<List<WardBoundaryResponse>> listWards(
            @AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(locations.listWards(actor, id));
    }

    @GetMapping("/locations/nearby")
    ApiResponse<NearbySearchResponse> findNearby(
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
            @RequestParam @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
            @RequestParam(required = false) @DecimalMin("1.0") @DecimalMax("5000.0") Double radiusMeters,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return ApiResponse.ok(locations.findNearby(actor, latitude, longitude, radiusMeters, limit));
    }
}
