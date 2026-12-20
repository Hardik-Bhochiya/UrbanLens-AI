package com.urbanlens.municipality.service;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.municipality.dto.MunicipalityDtos.CreateMunicipalAreaRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.MunicipalAreaResponse;
import com.urbanlens.municipality.dto.MunicipalityDtos.MunicipalityResponse;
import com.urbanlens.municipality.dto.MunicipalityDtos.UpdateMunicipalAreaRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.UpdateMunicipalityRequest;
import com.urbanlens.municipality.entity.MunicipalArea;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.municipality.repository.MunicipalAreaJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MunicipalityAdminService {
    private static final Sort WARD_SORT = Sort.by(Sort.Order.asc("code"), Sort.Order.asc("id"));

    private final MunicipalityJpaRepository municipalities;
    private final MunicipalAreaJpaRepository wards;
    private final AuditService audit;

    public MunicipalityAdminService(MunicipalityJpaRepository municipalities, MunicipalAreaJpaRepository wards,
            AuditService audit) {
        this.municipalities = municipalities;
        this.wards = wards;
        this.audit = audit;
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public MunicipalityResponse getMunicipality(AuthPrincipal actor) {
        Municipality municipality = municipalities.findById(actor.municipalityId()).orElseThrow(MunicipalityAdminService::notFound);
        return toMunicipalityResponse(municipality);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public MunicipalityResponse updateMunicipality(AuthPrincipal actor, UpdateMunicipalityRequest request) {
        String name = normalizeOptionalName(request.name(), "name");
        String wkt = normalizeOptionalWkt(request.boundaryWkt());
        if (name == null && wkt == null) {
            throw validationFailed("$", "NoFieldsToUpdate");
        }
        Municipality municipality = municipalities.findByIdForUpdate(actor.municipalityId())
                .orElseThrow(MunicipalityAdminService::notFound);
        if (wkt != null) {
            validateMultiPolygonWkt(wkt);
            if (!municipalities.boundaryCoversAllActiveWards(municipality.getId(), wkt)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
            }
            municipalities.updateBoundary(municipality.getId(), wkt);
            municipality = municipalities.findById(actor.municipalityId())
                    .orElseThrow(MunicipalityAdminService::notFound);
        }
        if (name != null) {
            municipality.updateName(name);
            municipality = municipalities.saveAndFlush(municipality);
        }
        audit.record(actor.municipalityId(), actor.userId(), "municipality.updated", "municipality",
                municipality.getId());
        return toMunicipalityResponse(municipality);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<MunicipalAreaResponse> listWards(AuthPrincipal actor, Boolean active, int page, int size) {
        var pageable = PageRequest.of(page, size, WARD_SORT);
        var result = active == null
                ? wards.findByMunicipalityId(actor.municipalityId(), pageable)
                : wards.findByMunicipalityIdAndActive(actor.municipalityId(), active, pageable);
        return PageResponse.of(result.map(this::toWardResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public MunicipalAreaResponse getWard(AuthPrincipal actor, UUID wardId) {
        MunicipalArea ward = wards.findByIdAndMunicipalityId(wardId, actor.municipalityId())
                .orElseThrow(MunicipalityAdminService::notFound);
        return toWardResponse(ward);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public MunicipalAreaResponse createWard(AuthPrincipal actor, CreateMunicipalAreaRequest request) {
        String code = request.code().strip();
        String name = requireNonBlank(request.name(), "name");
        String wkt = request.boundaryWkt().strip();

        municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(MunicipalityAdminService::notFound);
        if (wards.existsByMunicipalityIdAndCode(actor.municipalityId(), code)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        validateMultiPolygonWkt(wkt);
        validateContainedInMunicipality(actor.municipalityId(), wkt);

        UUID wardId;
        try {
            wardId = wards.insertWithBoundary(actor.municipalityId(), code, name, wkt);
        } catch (DataIntegrityViolationException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        MunicipalArea created = wards.findByIdAndMunicipalityId(wardId, actor.municipalityId())
                .orElseThrow(() -> new IllegalStateException("Created ward could not be reloaded"));
        audit.record(actor.municipalityId(), actor.userId(), "ward.created", "municipal_area", created.getId());
        return toWardResponse(created);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public MunicipalAreaResponse updateWard(AuthPrincipal actor, UUID wardId, UpdateMunicipalAreaRequest request) {
        String name = normalizeOptionalName(request.name(), "name");
        String wkt = normalizeOptionalWkt(request.boundaryWkt());
        if (name == null && wkt == null) {
            throw validationFailed("$", "NoFieldsToUpdate");
        }
        if (wkt != null) {
            municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(MunicipalityAdminService::notFound);
            validateMultiPolygonWkt(wkt);
            validateContainedInMunicipality(actor.municipalityId(), wkt);
        }
        MunicipalArea ward = wards.findByIdAndMunicipalityId(wardId, actor.municipalityId())
                .orElseThrow(MunicipalityAdminService::notFound);
        if (wkt != null) {
            wards.updateBoundary(ward.getId(), actor.municipalityId(), wkt);
            ward = wards.findByIdAndMunicipalityId(wardId, actor.municipalityId())
                    .orElseThrow(MunicipalityAdminService::notFound);
        }
        if (name != null) {
            ward.updateName(name);
            ward = wards.saveAndFlush(ward);
        }
        audit.record(actor.municipalityId(), actor.userId(), "ward.updated", "municipal_area", ward.getId());
        return toWardResponse(ward);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public MunicipalAreaResponse changeWardStatus(AuthPrincipal actor, UUID wardId, boolean active) {
        if (active) {
            municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(MunicipalityAdminService::notFound);
        }
        MunicipalArea ward = wards.findByIdAndMunicipalityId(wardId, actor.municipalityId())
                .orElseThrow(MunicipalityAdminService::notFound);
        if (active && !ward.isActive()) {
            String wkt = wards.findBoundaryWkt(ward.getId(), actor.municipalityId())
                    .orElseThrow(MunicipalityAdminService::notFound);
            validateContainedInMunicipality(actor.municipalityId(), wkt);
        }
        if (ward.isActive() != active) {
            ward.setActive(active);
            ward = wards.saveAndFlush(ward);
            audit.record(actor.municipalityId(), actor.userId(),
                    active ? "ward.activated" : "ward.deactivated", "municipal_area", ward.getId());
        }
        return toWardResponse(ward);
    }

    private void validateMultiPolygonWkt(String wkt) {
        boolean valid;
        try {
            valid = municipalities.isValidMultiPolygonWkt(wkt);
        } catch (DataAccessException malformed) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
        }
        if (!valid) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
        }
    }

    private void validateContainedInMunicipality(UUID municipalityId, String wkt) {
        boolean covered;
        try {
            covered = municipalities.municipalityCoversWkt(municipalityId, wkt);
        } catch (DataAccessException malformed) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
        }
        if (!covered) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_GEOMETRY);
        }
    }

    private MunicipalityResponse toMunicipalityResponse(Municipality municipality) {
        String wkt = municipalities.findBoundaryWkt(municipality.getId()).orElse(null);
        return new MunicipalityResponse(municipality.getId(), municipality.getCode(), municipality.getName(),
                municipality.isActive(), municipality.getVersion(), wkt, municipality.getCreatedAt(),
                municipality.getUpdatedAt());
    }

    private MunicipalAreaResponse toWardResponse(MunicipalArea ward) {
        String wkt = wards.findBoundaryWkt(ward.getId(), ward.getMunicipality().getId()).orElse(null);
        return new MunicipalAreaResponse(ward.getId(), ward.getMunicipality().getId(), ward.getCode(),
                ward.getName(), ward.isActive(), ward.getVersion(), wkt, ward.getCreatedAt(), ward.getUpdatedAt());
    }

    private static String normalizeOptionalName(String raw, String field) {
        if (raw == null) {
            return null;
        }
        return requireNonBlank(raw, field);
    }

    private static String normalizeOptionalWkt(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            throw validationFailed("boundaryWkt", "NotBlank");
        }
        return stripped;
    }

    private static String requireNonBlank(String raw, String field) {
        String stripped = raw.strip();
        if (stripped.isEmpty()) {
            throw validationFailed(field, "NotBlank");
        }
        return stripped;
    }

    private static ApiException validationFailed(String field, String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                List.of(new ValidationIssue(field, code)));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
    }
}
