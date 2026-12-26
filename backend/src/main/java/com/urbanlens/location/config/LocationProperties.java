package com.urbanlens.location.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanlens.location")
public record LocationProperties(
        String googleMapsApiKey,
        String googleMapsBaseUrl,
        Duration connectTimeout,
        Duration readTimeout,
        double defaultNearbyRadiusMeters,
        double maxNearbyRadiusMeters,
        double gpsInconsistencyDistanceMeters,
        double exifInconsistencyDistanceMeters,
        boolean flagOutOfAreaComplaints) {

    public LocationProperties {
        googleMapsApiKey = googleMapsApiKey == null ? "" : googleMapsApiKey.strip();
        googleMapsBaseUrl = googleMapsBaseUrl == null || googleMapsBaseUrl.isBlank()
                ? "https://maps.googleapis.com" : googleMapsBaseUrl.strip();
        connectTimeout = connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()
                ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null || readTimeout.isZero() || readTimeout.isNegative()
                ? Duration.ofSeconds(4) : readTimeout;
        defaultNearbyRadiusMeters = defaultNearbyRadiusMeters <= 0 ? 500.0 : defaultNearbyRadiusMeters;
        maxNearbyRadiusMeters = maxNearbyRadiusMeters <= 0 ? 5000.0 : maxNearbyRadiusMeters;
        gpsInconsistencyDistanceMeters = gpsInconsistencyDistanceMeters <= 0 ? 1000.0 : gpsInconsistencyDistanceMeters;
        exifInconsistencyDistanceMeters = exifInconsistencyDistanceMeters <= 0
                ? 2000.0 : exifInconsistencyDistanceMeters;
    }
}
