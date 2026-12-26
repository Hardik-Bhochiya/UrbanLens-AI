package com.urbanlens.location.client;

public interface GeocodingClient {
    GeocodingResult forwardGeocode(String address);

    GeocodingResult reverseGeocode(double latitude, double longitude);

    record StructuredAddress(
            String formattedAddress,
            String streetNumber,
            String route,
            String neighborhood,
            String locality,
            String administrativeArea,
            String postalCode,
            String country) {
    }

    record GeocodingResult(
            boolean available,
            boolean quotaExceeded,
            boolean found,
            Double latitude,
            Double longitude,
            StructuredAddress address,
            String providerStatus,
            String message) {

        public static GeocodingResult unavailable(String status, String message, boolean quotaExceeded) {
            return new GeocodingResult(false, quotaExceeded, false, null, null, null, status, message);
        }

        public static GeocodingResult notFound(String status) {
            return new GeocodingResult(true, false, false, null, null, null, status,
                    "No matching location found");
        }

        public static GeocodingResult success(double lat, double lon, StructuredAddress address) {
            return new GeocodingResult(true, false, true, lat, lon, address, "OK", null);
        }
    }
}
