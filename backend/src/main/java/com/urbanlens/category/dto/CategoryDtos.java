package com.urbanlens.category.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class CategoryDtos {
    public static final String CODE_PATTERN = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private CategoryDtos() {
    }

    public record CategoryResponse(UUID id, UUID municipalityId, String code, String name, String description,
                                   boolean active, long version, Instant createdAt, Instant updatedAt) {
    }

    public record PublicCategoryResponse(UUID id, String code, String name, String description) {
    }

    public record CreateCategoryRequest(
            @NotBlank @Pattern(regexp = CODE_PATTERN) String code,
            @NotBlank @Size(max = 160) String name,
            @Size(max = 2000) String description) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected category field");
        }
    }

    public record UpdateCategoryRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 2000) String description) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected category field");
        }
    }

    public record StatusUpdateRequest(@NotNull Boolean active) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected status field");
        }
    }

    public record CategoryDepartmentResponse(UUID id, UUID municipalityId, UUID categoryId, String categoryCode,
                                             String categoryName, UUID departmentId, String departmentCode,
                                             String departmentName, boolean primary, boolean active,
                                             long version, Instant createdAt, Instant updatedAt) {
    }

    public record CreateCategoryDepartmentRequest(
            @NotNull UUID categoryId,
            @NotNull UUID departmentId,
            @NotNull Boolean primary) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected category mapping field");
        }
    }

    public record UpdateCategoryDepartmentRequest(@NotNull Boolean primary) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected category mapping field");
        }
    }

    public record ResolvedRouteResponse(UUID categoryId, UUID departmentId, String departmentCode,
                                        String departmentName, boolean fallbackToDefaultTriage) {
    }
}
