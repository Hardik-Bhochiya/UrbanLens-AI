package com.urbanlens.municipality.controller;

import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.PageResponse;
import com.urbanlens.municipality.dto.MunicipalityDtos.CreateMunicipalAreaRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.MunicipalAreaResponse;
import com.urbanlens.municipality.dto.MunicipalityDtos.MunicipalityResponse;
import com.urbanlens.municipality.dto.MunicipalityDtos.StatusUpdateRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.UpdateMunicipalAreaRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.UpdateMunicipalityRequest;
import com.urbanlens.municipality.service.MunicipalityAdminService;
import com.urbanlens.security.AuthPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminMunicipalityController {
    private final MunicipalityAdminService municipalities;

    public AdminMunicipalityController(MunicipalityAdminService municipalities) {
        this.municipalities = municipalities;
    }

    @GetMapping("/municipality")
    ApiResponse<MunicipalityResponse> getMunicipality(@AuthenticationPrincipal AuthPrincipal actor) {
        return ApiResponse.ok(municipalities.getMunicipality(actor));
    }

    @PatchMapping("/municipality")
    ApiResponse<MunicipalityResponse> updateMunicipality(@AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody UpdateMunicipalityRequest request) {
        return ApiResponse.ok(municipalities.updateMunicipality(actor, request));
    }

    @GetMapping("/wards")
    ApiResponse<PageResponse<MunicipalAreaResponse>> listWards(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(municipalities.listWards(actor, active, page, size));
    }

    @GetMapping("/wards/{id}")
    ApiResponse<MunicipalAreaResponse> getWard(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(municipalities.getWard(actor, id));
    }

    @PostMapping("/wards")
    ResponseEntity<ApiResponse<MunicipalAreaResponse>> createWard(@AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateMunicipalAreaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(municipalities.createWard(actor, request)));
    }

    @PatchMapping("/wards/{id}")
    ApiResponse<MunicipalAreaResponse> updateWard(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody UpdateMunicipalAreaRequest request) {
        return ApiResponse.ok(municipalities.updateWard(actor, id, request));
    }

    @PatchMapping("/wards/{id}/status")
    ApiResponse<MunicipalAreaResponse> changeWardStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody StatusUpdateRequest request) {
        return ApiResponse.ok(municipalities.changeWardStatus(actor, id, request.active()));
    }
}
