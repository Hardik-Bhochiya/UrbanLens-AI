package com.urbanlens.department.controller;

import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.PageResponse;
import com.urbanlens.department.dto.DepartmentDtos.AddDepartmentMemberRequest;
import com.urbanlens.department.dto.DepartmentDtos.CreateDepartmentRequest;
import com.urbanlens.department.dto.DepartmentDtos.DepartmentMemberResponse;
import com.urbanlens.department.dto.DepartmentDtos.DepartmentResponse;
import com.urbanlens.department.dto.DepartmentDtos.StatusUpdateRequest;
import com.urbanlens.department.dto.DepartmentDtos.UpdateDepartmentRequest;
import com.urbanlens.department.service.DepartmentAdminService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/departments")
public class AdminDepartmentsController {
    private final DepartmentAdminService departments;

    public AdminDepartmentsController(DepartmentAdminService departments) {
        this.departments = departments;
    }

    @GetMapping
    ApiResponse<PageResponse<DepartmentResponse>> list(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(departments.listDepartments(actor, active, page, size));
    }

    @GetMapping("/default-triage")
    ApiResponse<DepartmentResponse> getDefaultTriage(@AuthenticationPrincipal AuthPrincipal actor) {
        return ApiResponse.ok(departments.getDefaultTriageDepartment(actor));
    }

    @GetMapping("/{id}")
    ApiResponse<DepartmentResponse> get(@AuthenticationPrincipal AuthPrincipal actor, @PathVariable UUID id) {
        return ApiResponse.ok(departments.getDepartment(actor, id));
    }

    @PostMapping
    ResponseEntity<ApiResponse<DepartmentResponse>> create(@AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateDepartmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(departments.createDepartment(actor, request)));
    }

    @PatchMapping("/{id}")
    ApiResponse<DepartmentResponse> update(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody UpdateDepartmentRequest request) {
        return ApiResponse.ok(departments.updateDepartment(actor, id, request));
    }

    @PatchMapping("/{id}/status")
    ApiResponse<DepartmentResponse> changeStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody StatusUpdateRequest request) {
        return ApiResponse.ok(departments.changeDepartmentStatus(actor, id, request.active()));
    }

    @PutMapping("/{id}/default-triage")
    ApiResponse<DepartmentResponse> setDefaultTriage(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(departments.setDefaultTriageDepartment(actor, id));
    }

    @GetMapping("/{departmentId}/members")
    ApiResponse<PageResponse<DepartmentMemberResponse>> listMembers(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID departmentId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(departments.listMembers(actor, departmentId, active, page, size));
    }

    @PostMapping("/{departmentId}/members")
    ResponseEntity<ApiResponse<DepartmentMemberResponse>> addMember(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID departmentId, @Valid @RequestBody AddDepartmentMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(departments.addMember(actor, departmentId, request)));
    }

    @PatchMapping("/{departmentId}/members/{memberId}/status")
    ApiResponse<DepartmentMemberResponse> changeMemberStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID departmentId, @PathVariable UUID memberId,
            @Valid @RequestBody StatusUpdateRequest request) {
        return ApiResponse.ok(departments.changeMemberStatus(actor, departmentId, memberId, request.active()));
    }
}
