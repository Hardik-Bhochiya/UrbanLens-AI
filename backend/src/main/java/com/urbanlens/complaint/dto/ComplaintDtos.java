package com.urbanlens.complaint.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.urbanlens.complaint.entity.ComplaintPriority;
import com.urbanlens.complaint.entity.ComplaintSource;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.location.entity.LocationSource;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ComplaintDtos {
    private ComplaintDtos() {
    }

    public record CreateDraftRequest(
            UUID categoryId,
            @Size(max = 160) String title,
            @Size(max = 5000) String description,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @DecimalMin("0.0") Double locationAccuracyMeters,
            LocationSource locationSource,
            @Size(max = 300) String address) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected complaint draft field");
        }
    }

    public record UpdateDraftRequest(
            UUID categoryId,
            @Size(max = 160) String title,
            @Size(max = 5000) String description,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @DecimalMin("0.0") Double locationAccuracyMeters,
            LocationSource locationSource,
            @Size(max = 300) String address) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected complaint draft field");
        }
    }

    public record SubmitDraftRequest(UUID idempotencyKey) {
        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected draft submission field");
        }
    }

    public record CreateComplaintRequest(
            @NotNull UUID categoryId,
            @NotBlank @Size(max = 160) String title,
            @NotBlank @Size(max = 5000) String description,
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @DecimalMin("0.0") Double locationAccuracyMeters,
            LocationSource locationSource,
            @Size(max = 300) String address,
            ComplaintSource source,
            UUID idempotencyKey) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected complaint field");
        }
    }

    public record ComplaintSummaryResponse(
            UUID id,
            String referenceNumber,
            UUID municipalityId,
            UUID citizenId,
            UUID categoryId,
            String categoryCode,
            String categoryName,
            UUID municipalAreaId,
            String municipalAreaCode,
            String municipalAreaName,
            UUID incidentId,
            String title,
            Double latitude,
            Double longitude,
            Double locationAccuracyMeters,
            LocationSource locationSource,
            boolean outOfArea,
            boolean needsLocationReview,
            String address,
            ComplaintSource source,
            ComplaintStatus status,
            ComplaintPriority priority,
            Instant submittedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record StatusHistoryEntryResponse(
            UUID id,
            long sequenceNo,
            ComplaintStatus oldStatus,
            ComplaintStatus newStatus,
            UUID changedByUserId,
            String reasonCode,
            Instant createdAt) {
    }

    public record ComplaintDetailResponse(
            UUID id,
            String referenceNumber,
            UUID municipalityId,
            UUID citizenId,
            UUID categoryId,
            String categoryCode,
            String categoryName,
            UUID municipalAreaId,
            String municipalAreaCode,
            String municipalAreaName,
            UUID incidentId,
            String title,
            String description,
            Double latitude,
            Double longitude,
            Double locationAccuracyMeters,
            LocationSource locationSource,
            boolean outOfArea,
            boolean needsLocationReview,
            String address,
            ComplaintSource source,
            ComplaintStatus status,
            ComplaintPriority priority,
            UUID idempotencyKey,
            List<UUID> imageIds,
            List<StatusHistoryEntryResponse> statusHistory,
            Instant submittedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record SubmissionResult(ComplaintDetailResponse complaint, boolean created) {
    }
}
