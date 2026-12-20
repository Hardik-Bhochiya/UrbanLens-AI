package com.urbanlens.category.controller;

import com.urbanlens.category.dto.CategoryDtos.PublicCategoryResponse;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.PageResponse;
import com.urbanlens.security.AuthPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class CategoryController {
    private static final String MUNICIPALITY_CODE = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private final CategoryService categories;

    public CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping("/categories")
    ApiResponse<PageResponse<PublicCategoryResponse>> listActiveCategories(
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(categories.listActiveCategories(actor, page, size));
    }

    @GetMapping("/categories/{id}")
    ApiResponse<PublicCategoryResponse> getActiveCategory(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id) {
        return ApiResponse.ok(categories.getActiveCategory(actor, id));
    }

    @GetMapping("/municipalities/{municipalityCode}/categories")
    ApiResponse<PageResponse<PublicCategoryResponse>> listPublicActiveCategories(
            @PathVariable @Pattern(regexp = MUNICIPALITY_CODE) String municipalityCode,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(categories.listPublicActiveCategories(municipalityCode, page, size));
    }
}
