package com.urbanlens;

import com.sun.net.httpserver.HttpServer;
import com.urbanlens.location.client.GoogleMapsGeocodingClient;
import com.urbanlens.location.config.LocationProperties;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleMapsGeocodingClientTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void missingApiKeyReturnsGracefulFallbackWithoutCallingNetwork() {
        var props = new LocationProperties("", "http://127.0.0.1:1",
                Duration.ofMillis(200), Duration.ofMillis(200), 500, 5000, 1000, 2000, true);
        var client = new GoogleMapsGeocodingClient(restClient(props), props);

        var result = client.forwardGeocode("MG Road");
        assertThat(result.available()).isFalse();
        assertThat(result.quotaExceeded()).isFalse();
        assertThat(result.providerStatus()).isEqualTo("KEY_NOT_CONFIGURED");
    }

    @Test
    void parsesValidGeocodingResponseAndStructuredAddress() throws Exception {
        String payload = """
                {
                  "status": "OK",
                  "results": [{
                    "formatted_address": "12 MG Road, Mumbai, Maharashtra 400001, India",
                    "geometry": { "location": { "lat": 18.96, "lng": 72.85 } },
                    "address_components": [
                      { "long_name": "12", "types": ["street_number"] },
                      { "long_name": "MG Road", "types": ["route"] },
                      { "long_name": "Mumbai", "types": ["locality"] },
                      { "long_name": "Maharashtra", "types": ["administrative_area_level_1"] },
                      { "long_name": "400001", "types": ["postal_code"] },
                      { "long_name": "India", "types": ["country"] }
                    ]
                  }]
                }
                """;
        String baseUrl = startMockServer(200, payload, 0);
        var props = new LocationProperties("test-key", baseUrl,
                Duration.ofSeconds(1), Duration.ofSeconds(2), 500, 5000, 1000, 2000, true);
        var client = new GoogleMapsGeocodingClient(restClient(props), props);

        var result = client.forwardGeocode("12 MG Road");
        assertThat(result.available()).isTrue();
        assertThat(result.found()).isTrue();
        assertThat(result.latitude()).isEqualTo(18.96);
        assertThat(result.longitude()).isEqualTo(72.85);
        assertThat(result.address().route()).isEqualTo("MG Road");
        assertThat(result.address().locality()).isEqualTo("Mumbai");
        assertThat(result.address().postalCode()).isEqualTo("400001");
    }

    @Test
    void handlesQuotaExhaustionHttp429AndZeroResultsGracefully() throws Exception {
        String baseUrl = startMockServer(200, "{\"status\":\"OVER_QUERY_LIMIT\",\"results\":[]}", 0);
        var props = new LocationProperties("test-key", baseUrl,
                Duration.ofSeconds(1), Duration.ofSeconds(2), 500, 5000, 1000, 2000, true);
        var client = new GoogleMapsGeocodingClient(restClient(props), props);

        var quota = client.forwardGeocode("Anywhere");
        assertThat(quota.available()).isFalse();
        assertThat(quota.quotaExceeded()).isTrue();
        assertThat(quota.providerStatus()).isEqualTo("OVER_QUERY_LIMIT");

        stopServer();
        String rateLimitUrl = startMockServer(429, "{}", 0);
        var rateProps = new LocationProperties("test-key", rateLimitUrl,
                Duration.ofSeconds(1), Duration.ofSeconds(2), 500, 5000, 1000, 2000, true);
        var rateClient = new GoogleMapsGeocodingClient(restClient(rateProps), rateProps);
        assertThat(rateClient.reverseGeocode(18.96, 72.85).quotaExceeded()).isTrue();

        stopServer();
        String zeroUrl = startMockServer(200, "{\"status\":\"ZERO_RESULTS\",\"results\":[]}", 0);
        var zeroProps = new LocationProperties("test-key", zeroUrl,
                Duration.ofSeconds(1), Duration.ofSeconds(2), 500, 5000, 1000, 2000, true);
        var zeroClient = new GoogleMapsGeocodingClient(restClient(zeroProps), zeroProps);
        var zero = zeroClient.forwardGeocode("Nonexistent place");
        assertThat(zero.available()).isTrue();
        assertThat(zero.found()).isFalse();
    }

    @Test
    void handlesReadTimeoutGracefully() throws Exception {
        String baseUrl = startMockServer(200, "{\"status\":\"OK\",\"results\":[]}", 700);
        var props = new LocationProperties("test-key", baseUrl,
                Duration.ofMillis(200), Duration.ofMillis(150), 500, 5000, 1000, 2000, true);
        var client = new GoogleMapsGeocodingClient(restClient(props), props);

        var result = client.reverseGeocode(18.96, 72.85);
        assertThat(result.available()).isFalse();
        assertThat(result.quotaExceeded()).isFalse();
        assertThat(result.providerStatus()).isEqualTo("PROVIDER_UNAVAILABLE");
    }

    private String startMockServer(int status, String body, long delayMs) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/maps/api/geocode/json", exchange -> {
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static RestClient restClient(LocationProperties props) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) props.connectTimeout().toMillis());
        factory.setReadTimeout((int) props.readTimeout().toMillis());
        return RestClient.builder().baseUrl(props.googleMapsBaseUrl()).requestFactory(factory).build();
    }
}
