package com.urbanlens.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.RequestCorrelationFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper objectMapper, JwtPrincipalAuthentication jwt,
            @Value("${urbanlens.cors.allowed-origins}") List<String> origins) throws Exception {
        if (origins.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS requires exact allowed origins");
        }
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", RequestCorrelationFilter.HEADER));
        cors.setAllowCredentials(false);
        cors.setExposedHeaders(List.of(RequestCorrelationFilter.HEADER));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);

        var paths = PathPatternRequestMatcher.withDefaults();
        var adminPaths = new OrRequestMatcher(
                paths.matcher(HttpMethod.POST, "/api/v1/admin/users"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/users/{id}/status"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/municipality"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/municipality"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/wards"),
                paths.matcher(HttpMethod.POST, "/api/v1/admin/wards"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/wards/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/wards/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/wards/{id}/status"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/departments"),
                paths.matcher(HttpMethod.POST, "/api/v1/admin/departments"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/departments/default-triage"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/departments/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/departments/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/departments/{id}/status"),
                paths.matcher(HttpMethod.PUT, "/api/v1/admin/departments/{id}/default-triage"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/departments/{departmentId}/members"),
                paths.matcher(HttpMethod.POST, "/api/v1/admin/departments/{departmentId}/members"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/departments/{departmentId}/members/{memberId}/status"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/categories"),
                paths.matcher(HttpMethod.POST, "/api/v1/admin/categories"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/categories/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/categories/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/categories/{id}/status"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/category-departments"),
                paths.matcher(HttpMethod.POST, "/api/v1/admin/category-departments"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/category-departments/resolve"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/category-departments/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/category-departments/{id}"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/admin/category-departments/{id}/status"),
                paths.matcher(HttpMethod.GET, "/api/v1/admin/audit-events"));
        var sessionPaths = new OrRequestMatcher(
                paths.matcher(HttpMethod.GET, "/api/v1/auth/me"),
                paths.matcher(HttpMethod.POST, "/api/v1/auth/logout"),
                paths.matcher(HttpMethod.GET, "/api/v1/categories"),
                paths.matcher(HttpMethod.GET, "/api/v1/categories/{id}"),
                paths.matcher(HttpMethod.POST, "/api/v1/complaints/drafts"),
                paths.matcher(HttpMethod.PATCH, "/api/v1/complaints/drafts/{id}"),
                paths.matcher(HttpMethod.POST, "/api/v1/complaints/drafts/{id}/submit"),
                paths.matcher(HttpMethod.POST, "/api/v1/complaints"),
                paths.matcher(HttpMethod.GET, "/api/v1/complaints/me"),
                paths.matcher(HttpMethod.GET, "/api/v1/complaints/{id}"),
                paths.matcher(HttpMethod.POST, "/api/v1/complaints/{id}/images"),
                paths.matcher(HttpMethod.GET, "/api/v1/complaints/{id}/images"),
                paths.matcher(HttpMethod.GET, "/api/v1/images/{id}/access-url"),
                paths.matcher(HttpMethod.DELETE, "/api/v1/images/{id}"),
                paths.matcher(HttpMethod.POST, "/api/v1/locations/geocode"),
                paths.matcher(HttpMethod.POST, "/api/v1/locations/reverse-geocode"),
                paths.matcher(HttpMethod.POST, "/api/v1/locations/validate"),
                paths.matcher(HttpMethod.GET, "/api/v1/locations/nearby"),
                paths.matcher(HttpMethod.GET, "/api/v1/municipalities/{id}/wards"));
        var secured = new OrRequestMatcher(adminPaths, sessionPaths);
        var bearerResolver = new DefaultBearerTokenResolver();
        AuthenticationEntryPoint unauthorized = (request, response, failure) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeError(response, objectMapper, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        };

        return http.cors(config -> config.configurationSource(source))
                .csrf(config -> config.disable())
                .requestCache(config -> config.disable())
                .sessionManagement(config -> config.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(config -> config.accessDeniedHandler(
                                (request, response, failure) -> writeError(response, objectMapper,
                                        HttpServletResponse.SC_FORBIDDEN, ErrorCode.ACCESS_DENIED))
                        .authenticationEntryPoint((request, response, failure) -> {
                            if (secured.matches(request)) {
                                unauthorized.commence(request, response, failure);
                            } else {
                                writeError(response, objectMapper, HttpServletResponse.SC_FORBIDDEN,
                                        ErrorCode.ACCESS_DENIED);
                            }
                        }))
                .oauth2ResourceServer(config -> config.authenticationEntryPoint(unauthorized)
                        .bearerTokenResolver(request -> secured.matches(request) ? bearerResolver.resolve(request) : null)
                        .jwt(resource -> resource.jwtAuthenticationConverter(jwt::authenticate)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/health", "/actuator/health",
                                "/api/v1/public/categories").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                                "/api/v1/auth/refresh").permitAll()
                        .requestMatchers(adminPaths).hasRole("ADMIN")
                        .requestMatchers(sessionPaths).authenticated()
                        .anyRequest().denyAll())
                .build();
    }

    private static void writeError(HttpServletResponse response, ObjectMapper objectMapper, int status, ErrorCode code)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ApiResponse.failure(code));
    }
}
