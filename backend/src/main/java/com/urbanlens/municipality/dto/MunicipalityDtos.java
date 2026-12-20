package com.urbanlens.municipality.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class MunicipalityDtos {
    public static final String CODE_PATTERN = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private MunicipalityDtos() {
    }

    public record MunicipalityResponse(UUID id, String code, String name, boolean active, long version,
                                       String boundaryWkt, Instant createdAt, Instant updatedAt) {
    }

    public record UpdateMunicipalityRequest(
            @Size(min = 1, max = 160) String name,
            @Size(min = 1, max = 200_000) String boundaryWkt) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected municipality field");
        }
    }

    public record MunicipalAreaResponse(UUID id, UUID municipalityId, String code, String name, boolean active,
                                        long version, String boundaryWkt, Instant createdAt, Instant updatedAt) {
    }

    public record CreateMunicipalAreaRequest(
            @NotBlank @Pattern(regexp = CODE_PATTERN) String code,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 200_000) String boundaryWkt) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected ward field");
        }
    }

    public record UpdateMunicipalAreaRequest(
            @Size(min = 1, max = 160) String name,
            @Size(min = 1, max = 200_000) String boundaryWkt) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected ward field");
        }
    }

    public record StatusUpdateRequest(@NotNull Boolean active) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected status field");
        }
    }
}
