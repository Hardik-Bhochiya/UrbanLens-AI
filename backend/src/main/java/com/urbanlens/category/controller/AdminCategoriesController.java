package com.urbanlens.category.controller;

import com.urbanlens.category.dto.CategoryDtos.CategoryDepartmentResponse;
import com.urbanlens.category.dto.CategoryDtos.CategoryResponse;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryDepartmentRequest;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryRequest;
import com.urbanlens.category.dto.CategoryDtos.ResolvedRouteResponse;
import com.urbanlens.category.dto.CategoryDtos.StatusUpdateRequest;
import com.urbanlens.category.dto.CategoryDtos.UpdateCategoryDepartmentRequest;
import com.urbanlens.category.dto.CategoryDtos.UpdateCategoryRequest;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.PageResponse;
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
public class AdminCategoriesController {
    private final CategoryService categories;

    public AdminCategoriesController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping("/categories")
    ApiResponse<PageResponse<CategoryResponse>> listCategories(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(categories.listCategories(actor, active, page, size));
    }

    @GetMapping("/categories/{id}")
    ApiResponse<CategoryResponse> getCategory(@AuthenticationPrincipal AuthPrincipal actor, @PathVariable UUID id) {
        return ApiResponse.ok(categories.getCategory(actor, id));
    }

    @PostMapping("/categories")
    ResponseEntity<ApiResponse<CategoryResponse>> createCategory(@AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateCategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(categories.createCategory(actor, request)));
    }

    @PatchMapping("/categories/{id}")
    ApiResponse<CategoryResponse> updateCategory(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody UpdateCategoryRequest request) {
        return ApiResponse.ok(categories.updateCategory(actor, id, request));
    }

    @PatchMapping("/categories/{id}/status")
    ApiResponse<CategoryResponse> changeCategoryStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody StatusUpdateRequest request) {
        return ApiResponse.ok(categories.changeCategoryStatus(actor, id, request.active()));
    }

    @GetMapping("/category-departments")
    ApiResponse<PageResponse<CategoryDepartmentResponse>> listMappings(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(categories.listMappings(actor, categoryId, active, page, size));
    }

    @GetMapping("/category-departments/resolve")
    ApiResponse<ResolvedRouteResponse> resolveRoute(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) UUID categoryId) {
        return ApiResponse.ok(categories.resolveRouteForAdmin(actor, categoryId));
    }

    @GetMapping("/category-departments/{id}")
    ApiResponse<CategoryDepartmentResponse> getMapping(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(categories.getMapping(actor, id));
    }

    @PostMapping("/category-departments")
    ResponseEntity<ApiResponse<CategoryDepartmentResponse>> createMapping(
            @AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateCategoryDepartmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(categories.createMapping(actor, request)));
    }

    @PatchMapping("/category-departments/{id}")
    ApiResponse<CategoryDepartmentResponse> updateMapping(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody UpdateCategoryDepartmentRequest request) {
        return ApiResponse.ok(categories.updateMapping(actor, id, request));
    }

    @PatchMapping("/category-departments/{id}/status")
    ApiResponse<CategoryDepartmentResponse> changeMappingStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody StatusUpdateRequest request) {
        return ApiResponse.ok(categories.changeMappingStatus(actor, id, request.active()));
    }
}
