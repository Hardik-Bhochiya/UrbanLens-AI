package com.urbanlens.category.service;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.category.dto.CategoryDtos.CategoryDepartmentResponse;
import com.urbanlens.category.dto.CategoryDtos.CategoryResponse;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryDepartmentRequest;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryRequest;
import com.urbanlens.category.dto.CategoryDtos.PublicCategoryResponse;
import com.urbanlens.category.dto.CategoryDtos.ResolvedRouteResponse;
import com.urbanlens.category.dto.CategoryDtos.UpdateCategoryDepartmentRequest;
import com.urbanlens.category.dto.CategoryDtos.UpdateCategoryRequest;
import com.urbanlens.category.entity.Category;
import com.urbanlens.category.entity.CategoryDepartment;
import com.urbanlens.category.repository.CategoryDepartmentJpaRepository;
import com.urbanlens.category.repository.CategoryJpaRepository;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.department.entity.Department;
import com.urbanlens.department.repository.DepartmentJpaRepository;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {
    private static final Sort CATEGORY_SORT = Sort.by(Sort.Order.asc("code"), Sort.Order.asc("id"));
    private static final Sort MAPPING_SORT = Sort.by(
            Sort.Order.desc("primary"), Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

    private final MunicipalityJpaRepository municipalities;
    private final CategoryJpaRepository categories;
    private final DepartmentJpaRepository departments;
    private final CategoryDepartmentJpaRepository mappings;
    private final AuditService audit;
    private final String configuredMunicipalityCode;

    public CategoryService(MunicipalityJpaRepository municipalities, CategoryJpaRepository categories,
            DepartmentJpaRepository departments, CategoryDepartmentJpaRepository mappings, AuditService audit,
            @Value("${urbanlens.municipality.code:}") String configuredMunicipalityCode) {
        this.municipalities = municipalities;
        this.categories = categories;
        this.departments = departments;
        this.mappings = mappings;
        this.audit = audit;
        this.configuredMunicipalityCode = configuredMunicipalityCode == null ? "" : configuredMunicipalityCode.strip();
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> listCategories(AuthPrincipal actor, Boolean active, int page, int size) {
        var pageable = PageRequest.of(page, size, CATEGORY_SORT);
        var result = active == null
                ? categories.findByMunicipalityId(actor.municipalityId(), pageable)
                : categories.findByMunicipalityIdAndActive(actor.municipalityId(), active, pageable);
        return PageResponse.of(result.map(CategoryService::toResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public CategoryResponse getCategory(AuthPrincipal actor, UUID categoryId) {
        return toResponse(categories.findByIdAndMunicipalityId(categoryId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryResponse createCategory(AuthPrincipal actor, CreateCategoryRequest request) {
        String code = request.code().strip();
        String name = requireNonBlank(request.name(), "name");
        String description = normalizeDescription(request.description());
        if (categories.existsByMunicipalityIdAndCode(actor.municipalityId(), code)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        Category category;
        try {
            category = categories.saveAndFlush(new Category(
                    municipalities.getReferenceById(actor.municipalityId()), code, name, description));
        } catch (DataIntegrityViolationException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        audit.record(actor.municipalityId(), actor.userId(), "category.created", "category", category.getId());
        return toResponse(category);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryResponse updateCategory(AuthPrincipal actor, UUID categoryId, UpdateCategoryRequest request) {
        String name = requireNonBlank(request.name(), "name");
        String description = normalizeDescription(request.description());
        Category category = categories.findByIdAndMunicipalityId(categoryId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        category.update(name, description);
        category = categories.saveAndFlush(category);
        audit.record(actor.municipalityId(), actor.userId(), "category.updated", "category", category.getId());
        return toResponse(category);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryResponse changeCategoryStatus(AuthPrincipal actor, UUID categoryId, boolean active) {
        Category category = categories.findByIdAndMunicipalityId(categoryId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        if (category.isActive() != active) {
            category.setActive(active);
            category = categories.saveAndFlush(category);
            audit.record(actor.municipalityId(), actor.userId(),
                    active ? "category.activated" : "category.deactivated", "category", category.getId());
        }
        return toResponse(category);
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<PublicCategoryResponse> listActiveCategories(AuthPrincipal actor, int page, int size) {
        var pageable = PageRequest.of(page, size, CATEGORY_SORT);
        var result = categories.findByMunicipalityIdAndActive(actor.municipalityId(), true, pageable);
        return PageResponse.of(result.map(CategoryService::toPublicResponse));
    }

    @PreAuthorize("isAuthenticated() and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PublicCategoryResponse getActiveCategory(AuthPrincipal actor, UUID categoryId) {
        return toPublicResponse(categories.findByIdAndMunicipalityIdAndActiveTrue(categoryId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound));
    }

    @Transactional(readOnly = true)
    public PageResponse<PublicCategoryResponse> listPublicActiveCategories(int page, int size) {
        Municipality municipality;
        if (!configuredMunicipalityCode.isEmpty()) {
            municipality = municipalities.findByCodeAndActiveTrue(configuredMunicipalityCode)
                    .orElseThrow(CategoryService::notFound);
        } else {
            List<Municipality> active = municipalities.findAllByActiveTrue();
            if (active.size() > 1) {
                throw new IllegalStateException(
                        "Multiple active municipalities found; configure urbanlens.municipality.code");
            }
            municipality = active.stream().findFirst().orElseThrow(CategoryService::notFound);
        }
        var pageable = PageRequest.of(page, size, CATEGORY_SORT);
        var result = categories.findByMunicipalityIdAndActive(municipality.getId(), true, pageable);
        return PageResponse.of(result.map(CategoryService::toPublicResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<CategoryDepartmentResponse> listMappings(AuthPrincipal actor, UUID categoryId,
            Boolean active, int page, int size) {
        var pageable = PageRequest.of(page, size, MAPPING_SORT);
        var municipalityId = actor.municipalityId();
        var result = categoryId != null
                ? (active == null
                        ? mappings.findByMunicipalityIdAndCategoryId(municipalityId, categoryId, pageable)
                        : mappings.findByMunicipalityIdAndCategoryIdAndActive(municipalityId, categoryId, active,
                                pageable))
                : (active == null
                        ? mappings.findByMunicipalityId(municipalityId, pageable)
                        : mappings.findByMunicipalityIdAndActive(municipalityId, active, pageable));
        return PageResponse.of(result.map(CategoryService::toMappingResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public CategoryDepartmentResponse getMapping(AuthPrincipal actor, UUID mappingId) {
        return toMappingResponse(mappings.findByIdAndMunicipalityId(mappingId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryDepartmentResponse createMapping(AuthPrincipal actor, CreateCategoryDepartmentRequest request) {
        boolean primary = Boolean.TRUE.equals(request.primary());
        if (primary) {
            municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(CategoryService::notFound);
        }
        Category category = categories.findByIdAndMunicipalityId(request.categoryId(), actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        Department department = departments.findByIdAndMunicipalityId(request.departmentId(), actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        if (!category.isActive() || !department.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
        }
        if (mappings.existsByMunicipalityIdAndCategoryIdAndDepartmentId(
                actor.municipalityId(), category.getId(), department.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        if (primary) {
            mappings.clearActivePrimaryRouteExcept(actor.municipalityId(), category.getId(), new UUID(0L, 0L));
            category = categories.findByIdAndMunicipalityId(request.categoryId(), actor.municipalityId())
                    .orElseThrow(CategoryService::notFound);
            department = departments.findByIdAndMunicipalityId(request.departmentId(), actor.municipalityId())
                    .orElseThrow(CategoryService::notFound);
        }
        CategoryDepartment saved;
        try {
            saved = mappings.saveAndFlush(new CategoryDepartment(
                    municipalities.getReferenceById(actor.municipalityId()), category, department, primary));
        } catch (DataIntegrityViolationException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        audit.record(actor.municipalityId(), actor.userId(), "category_department.created",
                "category_department", saved.getId());
        return toMappingResponse(saved);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryDepartmentResponse updateMapping(AuthPrincipal actor, UUID mappingId,
            UpdateCategoryDepartmentRequest request) {
        boolean primary = Boolean.TRUE.equals(request.primary());
        if (primary) {
            municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(CategoryService::notFound);
        }
        CategoryDepartment mapping = mappings.findByIdAndMunicipalityId(mappingId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        if (primary && mapping.isActive()) {
            if (!mapping.getCategory().isActive() || !mapping.getDepartment().isActive()) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
            }
            mappings.clearActivePrimaryRouteExcept(actor.municipalityId(), mapping.getCategory().getId(),
                    mapping.getId());
            mapping = mappings.findByIdAndMunicipalityId(mappingId, actor.municipalityId())
                    .orElseThrow(CategoryService::notFound);
        }
        if (mapping.isPrimary() != primary) {
            mapping.setPrimary(primary);
            mapping = mappings.saveAndFlush(mapping);
            audit.record(actor.municipalityId(), actor.userId(), "category_department.updated",
                    "category_department", mapping.getId());
        }
        return toMappingResponse(mapping);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public CategoryDepartmentResponse changeMappingStatus(AuthPrincipal actor, UUID mappingId, boolean active) {
        CategoryDepartment mapping = mappings.findByIdAndMunicipalityId(mappingId, actor.municipalityId())
                .orElseThrow(CategoryService::notFound);
        if (active && !mapping.isActive()) {
            if (!mapping.getCategory().isActive() || !mapping.getDepartment().isActive()) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
            }
            if (mapping.isPrimary()) {
                municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(CategoryService::notFound);
                mappings.clearActivePrimaryRouteExcept(actor.municipalityId(), mapping.getCategory().getId(),
                        mapping.getId());
                mapping = mappings.findByIdAndMunicipalityId(mappingId, actor.municipalityId())
                        .orElseThrow(CategoryService::notFound);
            }
        }
        if (mapping.isActive() != active) {
            mapping.setActive(active);
            mapping = mappings.saveAndFlush(mapping);
            audit.record(actor.municipalityId(), actor.userId(),
                    active ? "category_department.activated" : "category_department.deactivated",
                    "category_department", mapping.getId());
        }
        return toMappingResponse(mapping);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public ResolvedRouteResponse resolveRouteForAdmin(AuthPrincipal actor, UUID categoryId) {
        return resolveRoutingDepartment(actor.municipalityId(), categoryId)
                .orElseThrow(CategoryService::notFound);
    }

    @Transactional(readOnly = true)
    public Optional<ResolvedRouteResponse> resolveRoutingDepartment(UUID municipalityId, UUID categoryId) {
        if (categoryId != null) {
            var primary = mappings.findActivePrimaryRoute(municipalityId, categoryId);
            if (primary.isPresent()) {
                Department dept = primary.get().getDepartment();
                return Optional.of(new ResolvedRouteResponse(
                        categoryId, dept.getId(), dept.getCode(), dept.getName(), false));
            }
        }
        return departments.findByMunicipalityIdAndActiveTrueAndDefaultTriageTrue(municipalityId)
                .map(dept -> new ResolvedRouteResponse(
                        categoryId, dept.getId(), dept.getCode(), dept.getName(), true));
    }

    private static CategoryResponse toResponse(Category category) {
        return new CategoryResponse(
                category.getId(),
                category.getMunicipality().getId(),
                category.getCode(),
                category.getName(),
                category.getDescription(),
                category.isActive(),
                category.getVersion(),
                category.getCreatedAt(),
                category.getUpdatedAt());
    }

    private static PublicCategoryResponse toPublicResponse(Category category) {
        return new PublicCategoryResponse(
                category.getId(),
                category.getCode(),
                category.getName(),
                category.getDescription());
    }

    private static CategoryDepartmentResponse toMappingResponse(CategoryDepartment mapping) {
        return new CategoryDepartmentResponse(
                mapping.getId(),
                mapping.getMunicipality().getId(),
                mapping.getCategory().getId(),
                mapping.getCategory().getCode(),
                mapping.getCategory().getName(),
                mapping.getDepartment().getId(),
                mapping.getDepartment().getCode(),
                mapping.getDepartment().getName(),
                mapping.isPrimary(),
                mapping.isActive(),
                mapping.getVersion(),
                mapping.getCreatedAt(),
                mapping.getUpdatedAt());
    }

    private static String normalizeDescription(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static String requireNonBlank(String raw, String field) {
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    List.of(new ValidationIssue(field, "NotBlank")));
        }
        return stripped;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
    }
}
