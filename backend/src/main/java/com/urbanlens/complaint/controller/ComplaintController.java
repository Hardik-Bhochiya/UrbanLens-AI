package com.urbanlens.complaint.controller;

import com.urbanlens.common.ApiException;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintDetailResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.ComplaintSummaryResponse;
import com.urbanlens.complaint.dto.ComplaintDtos.CreateComplaintRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.CreateDraftRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.SubmissionResult;
import com.urbanlens.complaint.dto.ComplaintDtos.SubmitDraftRequest;
import com.urbanlens.complaint.dto.ComplaintDtos.UpdateDraftRequest;
import com.urbanlens.complaint.entity.ComplaintStatus;
import com.urbanlens.complaint.service.ComplaintService;
import com.urbanlens.security.AuthPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/complaints")
public class ComplaintController {
    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final ComplaintService complaints;

    public ComplaintController(ComplaintService complaints) {
        this.complaints = complaints;
    }

    @PostMapping("/drafts")
    ResponseEntity<ApiResponse<ComplaintDetailResponse>> createDraft(
            @AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateDraftRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(complaints.createDraft(actor, request)));
    }

    @PatchMapping("/drafts/{id}")
    ApiResponse<ComplaintDetailResponse> updateDraft(
            @AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDraftRequest request) {
        return ApiResponse.ok(complaints.updateDraft(actor, id, request));
    }

    @PostMapping("/drafts/{id}/submit")
    ResponseEntity<ApiResponse<ComplaintDetailResponse>> submitDraft(
            @AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) UUID headerKey,
            @Valid @RequestBody(required = false) SubmitDraftRequest body) {
        UUID key = resolveIdempotencyKey(headerKey, body == null ? null : body.idempotencyKey());
        return toSubmissionResponse(complaints.submitDraft(actor, id, key));
    }

    @PostMapping
    ResponseEntity<ApiResponse<ComplaintDetailResponse>> submitComplaint(
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) UUID headerKey,
            @Valid @RequestBody CreateComplaintRequest request) {
        UUID key = resolveIdempotencyKey(headerKey, request.idempotencyKey());
        return toSubmissionResponse(complaints.submitComplaint(actor, request, key));
    }

    @GetMapping("/me")
    ApiResponse<PageResponse<ComplaintSummaryResponse>> listMyComplaints(
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) ComplaintStatus status,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(complaints.listMyComplaints(actor, status, categoryId, page, size));
    }

    @GetMapping("/{id}")
    ApiResponse<ComplaintDetailResponse> getMyComplaint(
            @AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(complaints.getMyComplaint(actor, id));
    }

    private static UUID resolveIdempotencyKey(UUID headerKey, UUID bodyKey) {
        if (headerKey != null && bodyKey != null && !headerKey.equals(bodyKey)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    List.of(new ValidationIssue("idempotencyKey", "Mismatch")));
        }
        UUID resolved = headerKey != null ? headerKey : bodyKey;
        if (resolved == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    List.of(new ValidationIssue("idempotencyKey", "NotNull")));
        }
        return resolved;
    }

    private static ResponseEntity<ApiResponse<ComplaintDetailResponse>> toSubmissionResponse(SubmissionResult result) {
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(ApiResponse.ok(result.complaint()));
    }
}
