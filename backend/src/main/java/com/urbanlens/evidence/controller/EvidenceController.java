package com.urbanlens.evidence.controller;

import com.urbanlens.common.ApiResponse;
import com.urbanlens.evidence.dto.EvidenceDtos.ComplaintImageResponse;
import com.urbanlens.evidence.dto.EvidenceDtos.ImageAccessUrlResponse;
import com.urbanlens.evidence.service.EvidenceService;
import com.urbanlens.security.AuthPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class EvidenceController {
    private final EvidenceService evidence;

    public EvidenceController(EvidenceService evidence) {
        this.evidence = evidence;
    }

    @PostMapping(value = "/complaints/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ApiResponse<ComplaintImageResponse>> uploadImage(
            @AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(evidence.uploadImage(actor, id, file)));
    }

    @GetMapping("/complaints/{id}/images")
    ApiResponse<List<ComplaintImageResponse>> listImages(
            @AuthenticationPrincipal AuthPrincipal actor,
            Authentication authentication,
            @PathVariable UUID id) {
        return ApiResponse.ok(evidence.listComplaintImages(actor, authentication, id));
    }

    @GetMapping("/images/{id}/access-url")
    ApiResponse<ImageAccessUrlResponse> getAccessUrl(
            @AuthenticationPrincipal AuthPrincipal actor,
            Authentication authentication,
            @PathVariable UUID id) {
        return ApiResponse.ok(evidence.generateAccessUrl(actor, authentication, id));
    }

    @DeleteMapping("/images/{id}")
    ResponseEntity<Void> deleteImage(
            @AuthenticationPrincipal AuthPrincipal actor,
            Authentication authentication,
            @PathVariable UUID id) {
        evidence.deleteImage(actor, authentication, id);
        return ResponseEntity.noContent().build();
    }
}
