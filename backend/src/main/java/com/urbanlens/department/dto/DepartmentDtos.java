package com.urbanlens.department.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class DepartmentDtos {
    public static final String CODE_PATTERN = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private DepartmentDtos() {
    }

    public record DepartmentResponse(UUID id, UUID municipalityId, String code, String name, boolean active,
                                     boolean defaultTriage, long version, Instant createdAt, Instant updatedAt) {
    }

    public record CreateDepartmentRequest(
            @NotBlank @Pattern(regexp = CODE_PATTERN) String code,
            @NotBlank @Size(max = 160) String name) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected department field");
        }
    }

    public record UpdateDepartmentRequest(@NotBlank @Size(max = 160) String name) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected department field");
        }
    }

    public record StatusUpdateRequest(@NotNull Boolean active) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected status field");
        }
    }

    public record DepartmentMemberResponse(UUID id, UUID departmentId, UUID userId, String email,
                                           String displayName, boolean active, long version,
                                           Instant createdAt, Instant updatedAt) {
    }

    public record AddDepartmentMemberRequest(@NotNull UUID userId) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected department member field");
        }
    }
}
