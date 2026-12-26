package com.urbanlens.location.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.urbanlens.location.config.LocationProperties;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GoogleMapsGeocodingClient implements GeocodingClient {
    private static final Logger log = LoggerFactory.getLogger(GoogleMapsGeocodingClient.class);

    private final RestClient client;
    private final LocationProperties properties;

    public GoogleMapsGeocodingClient(@Qualifier("googleMapsRestClient") RestClient client,
            LocationProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public GeocodingResult forwardGeocode(String address) {
        if (properties.googleMapsApiKey().isEmpty()) {
            return GeocodingResult.unavailable("KEY_NOT_CONFIGURED",
                    "Google Maps geocoding is not configured; supply manual coordinates or address", false);
        }
        try {
            JsonNode body = client.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/maps/api/geocode/json")
                            .queryParam("address", address)
                            .queryParam("key", properties.googleMapsApiKey())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            return parseResponse(body);
        } catch (RestClientResponseException ex) {
            return handleHttpFailure(ex.getStatusCode());
        } catch (ResourceAccessException ex) {
            log.atWarn().addKeyValue("reason", "timeout_or_network")
                    .log("Google Maps forward geocoding request failed");
            return GeocodingResult.unavailable("PROVIDER_UNAVAILABLE",
                    "Geocoding service temporarily unavailable; manual coordinates may be used", false);
        } catch (RuntimeException ex) {
            log.atWarn().addKeyValue("exceptionType", ex.getClass().getSimpleName())
                    .log("Unexpected error during forward geocoding");
            return GeocodingResult.unavailable("PROVIDER_ERROR",
                    "Geocoding service error; manual coordinates may be used", false);
        }
    }

    @Override
    public GeocodingResult reverseGeocode(double latitude, double longitude) {
        if (properties.googleMapsApiKey().isEmpty()) {
            return GeocodingResult.unavailable("KEY_NOT_CONFIGURED",
                    "Google Maps geocoding is not configured; supply manual address", false);
        }
        try {
            String latlng = latitude + "," + longitude;
            JsonNode body = client.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/maps/api/geocode/json")
                            .queryParam("latlng", latlng)
                            .queryParam("key", properties.googleMapsApiKey())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            return parseResponse(body);
        } catch (RestClientResponseException ex) {
            return handleHttpFailure(ex.getStatusCode());
        } catch (ResourceAccessException ex) {
            log.atWarn().addKeyValue("reason", "timeout_or_network")
                    .log("Google Maps reverse geocoding request failed");
            return GeocodingResult.unavailable("PROVIDER_UNAVAILABLE",
                    "Geocoding service temporarily unavailable; manual address may be used", false);
        } catch (RuntimeException ex) {
            log.atWarn().addKeyValue("exceptionType", ex.getClass().getSimpleName())
                    .log("Unexpected error during reverse geocoding");
            return GeocodingResult.unavailable("PROVIDER_ERROR",
                    "Geocoding service error; manual address may be used", false);
        }
    }

    private GeocodingResult handleHttpFailure(HttpStatusCode status) {
        if (status.value() == 429) {
            return GeocodingResult.unavailable("OVER_QUERY_LIMIT",
                    "Geocoding quota exceeded; please provide coordinates or address manually", true);
        }
        log.atWarn().addKeyValue("status", status.value()).log("Google Maps returned non-2xx HTTP status");
        return GeocodingResult.unavailable("PROVIDER_ERROR",
                "Geocoding service returned an error; manual input may be used", false);
    }

    private GeocodingResult parseResponse(JsonNode body) {
        if (body == null) {
            return GeocodingResult.unavailable("EMPTY_RESPONSE",
                    "Geocoding provider returned an empty response", false);
        }
        String status = body.path("status").asText("UNKNOWN");
        return switch (status) {
            case "OK" -> extractFirstResult(body);
            case "ZERO_RESULTS" -> GeocodingResult.notFound(status);
            case "OVER_QUERY_LIMIT", "OVER_DAILY_LIMIT" -> GeocodingResult.unavailable(
                    status, "Geocoding quota exceeded; please provide coordinates or address manually", true);
            case "REQUEST_DENIED" -> GeocodingResult.unavailable(
                    status, "Geocoding request was denied by provider configuration", false);
            case "INVALID_REQUEST" -> GeocodingResult.unavailable(
                    status, "Geocoding request parameters were rejected by provider", false);
            default -> GeocodingResult.unavailable(
                    status, "Geocoding service returned an unexpected status", false);
        };
    }

    private GeocodingResult extractFirstResult(JsonNode body) {
        JsonNode results = body.path("results");
        if (!results.isArray() || results.isEmpty()) {
            return GeocodingResult.notFound("ZERO_RESULTS");
        }
        JsonNode first = results.get(0);
        JsonNode locationNode = first.path("geometry").path("location");
        if (!locationNode.has("lat") || !locationNode.has("lng")
                || !locationNode.get("lat").isNumber() || !locationNode.get("lng").isNumber()) {
            return GeocodingResult.unavailable("INVALID_RESPONSE",
                    "Provider response missing valid coordinates", false);
        }
        double lat = locationNode.get("lat").asDouble();
        double lon = locationNode.get("lng").asDouble();
        if (!Double.isFinite(lat) || !Double.isFinite(lon)
                || lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
            return GeocodingResult.unavailable("INVALID_RESPONSE",
                    "Provider response contained out-of-range coordinates", false);
        }
        return GeocodingResult.success(lat, lon, extractAddress(first));
    }

    private static StructuredAddress extractAddress(JsonNode result) {
        Map<String, String> byType = new HashMap<>();
        JsonNode components = result.path("address_components");
        if (components.isArray()) {
            for (JsonNode component : components) {
                String value = component.path("long_name").asText(null);
                if (value == null || value.isBlank()) {
                    continue;
                }
                for (JsonNode typeNode : component.path("types")) {
                    byType.putIfAbsent(typeNode.asText(), value);
                }
            }
        }
        String neighborhood = byType.getOrDefault("neighborhood",
                byType.getOrDefault("sublocality_level_1", byType.get("sublocality")));
        return new StructuredAddress(
                result.path("formatted_address").asText(null),
                byType.get("street_number"),
                byType.get("route"),
                neighborhood,
                byType.get("locality"),
                byType.get("administrative_area_level_1"),
                byType.get("postal_code"),
                byType.get("country"));
    }
}
