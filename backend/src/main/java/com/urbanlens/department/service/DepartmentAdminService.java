package com.urbanlens.department.service;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.PageResponse;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.department.dto.DepartmentDtos.AddDepartmentMemberRequest;
import com.urbanlens.department.dto.DepartmentDtos.CreateDepartmentRequest;
import com.urbanlens.department.dto.DepartmentDtos.DepartmentMemberResponse;
import com.urbanlens.department.dto.DepartmentDtos.DepartmentResponse;
import com.urbanlens.department.dto.DepartmentDtos.UpdateDepartmentRequest;
import com.urbanlens.department.entity.Department;
import com.urbanlens.department.entity.DepartmentMember;
import com.urbanlens.department.repository.DepartmentJpaRepository;
import com.urbanlens.department.repository.DepartmentMemberJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.Role;
import com.urbanlens.user.entity.UserAccount;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import com.urbanlens.user.repository.UserRoleJpaRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentAdminService {
    private static final Sort DEPARTMENT_SORT = Sort.by(Sort.Order.asc("code"), Sort.Order.asc("id"));
    private static final Sort MEMBER_SORT = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

    private final MunicipalityJpaRepository municipalities;
    private final DepartmentJpaRepository departments;
    private final DepartmentMemberJpaRepository members;
    private final UserAccountJpaRepository users;
    private final UserRoleJpaRepository userRoles;
    private final AuditService audit;

    public DepartmentAdminService(MunicipalityJpaRepository municipalities, DepartmentJpaRepository departments,
            DepartmentMemberJpaRepository members, UserAccountJpaRepository users,
            UserRoleJpaRepository userRoles, AuditService audit) {
        this.municipalities = municipalities;
        this.departments = departments;
        this.members = members;
        this.users = users;
        this.userRoles = userRoles;
        this.audit = audit;
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<DepartmentResponse> listDepartments(AuthPrincipal actor, Boolean active, int page, int size) {
        var pageable = PageRequest.of(page, size, DEPARTMENT_SORT);
        var result = active == null
                ? departments.findByMunicipalityId(actor.municipalityId(), pageable)
                : departments.findByMunicipalityIdAndActive(actor.municipalityId(), active, pageable);
        return PageResponse.of(result.map(DepartmentAdminService::toResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public DepartmentResponse getDepartment(AuthPrincipal actor, UUID departmentId) {
        return toResponse(departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public DepartmentResponse getDefaultTriageDepartment(AuthPrincipal actor) {
        return toResponse(departments.findByMunicipalityIdAndActiveTrueAndDefaultTriageTrue(actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentResponse createDepartment(AuthPrincipal actor, CreateDepartmentRequest request) {
        String code = request.code().strip();
        String name = requireNonBlank(request.name(), "name");
        if (departments.existsByMunicipalityIdAndCode(actor.municipalityId(), code)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        Department department;
        try {
            department = departments.saveAndFlush(new Department(
                    municipalities.getReferenceById(actor.municipalityId()), code, name));
        } catch (DataIntegrityViolationException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        audit.record(actor.municipalityId(), actor.userId(), "department.created", "department", department.getId());
        return toResponse(department);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentResponse updateDepartment(AuthPrincipal actor, UUID departmentId,
            UpdateDepartmentRequest request) {
        String name = requireNonBlank(request.name(), "name");
        Department department = departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        department.updateName(name);
        department = departments.saveAndFlush(department);
        audit.record(actor.municipalityId(), actor.userId(), "department.updated", "department", department.getId());
        return toResponse(department);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentResponse changeDepartmentStatus(AuthPrincipal actor, UUID departmentId, boolean active) {
        Department department = departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        if (department.isActive() != active) {
            department.setActive(active);
            if (!active && department.isDefaultTriage()) {
                department.setDefaultTriage(false);
            }
            department = departments.saveAndFlush(department);
            audit.record(actor.municipalityId(), actor.userId(),
                    active ? "department.activated" : "department.deactivated", "department", department.getId());
        }
        return toResponse(department);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentResponse setDefaultTriageDepartment(AuthPrincipal actor, UUID departmentId) {
        municipalities.findByIdForUpdate(actor.municipalityId()).orElseThrow(DepartmentAdminService::notFound);
        Department department = departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        if (!department.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
        }
        departments.clearDefaultTriageExcept(actor.municipalityId(), department.getId());
        department = departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        department.setDefaultTriage(true);
        department = departments.saveAndFlush(department);
        audit.record(actor.municipalityId(), actor.userId(), "department.default_triage_set",
                "department", department.getId());
        return toResponse(department);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional(readOnly = true)
    public PageResponse<DepartmentMemberResponse> listMembers(AuthPrincipal actor, UUID departmentId,
            Boolean active, int page, int size) {
        if (departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId()).isEmpty()) {
            throw notFound();
        }
        var pageable = PageRequest.of(page, size, MEMBER_SORT);
        var result = active == null
                ? members.findByDepartmentIdAndDepartmentMunicipalityId(departmentId, actor.municipalityId(), pageable)
                : members.findByDepartmentIdAndDepartmentMunicipalityIdAndActive(departmentId,
                        actor.municipalityId(), active, pageable);
        return PageResponse.of(result.map(DepartmentAdminService::toMemberResponse));
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentMemberResponse addMember(AuthPrincipal actor, UUID departmentId,
            AddDepartmentMemberRequest request) {
        Department department = departments.findByIdAndMunicipalityId(departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        if (!department.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
        }
        UserAccount user = users.findById(request.userId()).orElseThrow(DepartmentAdminService::notFound);
        if (!"active".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
        }
        if (!userRoles.existsByMunicipalityIdAndUserIdAndRoleCodeAndActiveTrue(
                actor.municipalityId(), user.getId(), Role.OFFICER.databaseCode())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        if (members.existsByDepartmentIdAndUserId(department.getId(), user.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        DepartmentMember saved;
        try {
            saved = members.saveAndFlush(new DepartmentMember(department, user));
        } catch (DataIntegrityViolationException conflict) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
        }
        audit.record(actor.municipalityId(), actor.userId(), "department_member.added",
                "department_member", saved.getId());
        return toMemberResponse(saved);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public DepartmentMemberResponse changeMemberStatus(AuthPrincipal actor, UUID departmentId, UUID memberId,
            boolean active) {
        DepartmentMember member = members.findByIdAndDepartmentIdAndDepartmentMunicipalityId(
                        memberId, departmentId, actor.municipalityId())
                .orElseThrow(DepartmentAdminService::notFound);
        if (active) {
            if (!member.getDepartment().isActive() || !"active".equals(member.getUser().getStatus())) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.INACTIVE_REFERENCE);
            }
            if (!userRoles.existsByMunicipalityIdAndUserIdAndRoleCodeAndActiveTrue(
                    actor.municipalityId(), member.getUser().getId(), Role.OFFICER.databaseCode())) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT);
            }
        }
        if (member.isActive() != active) {
            member.setActive(active);
            member = members.saveAndFlush(member);
            audit.record(actor.municipalityId(), actor.userId(),
                    active ? "department_member.activated" : "department_member.deactivated",
                    "department_member", member.getId());
        }
        return toMemberResponse(member);
    }

    private static DepartmentResponse toResponse(Department department) {
        return new DepartmentResponse(
                department.getId(),
                department.getMunicipality().getId(),
                department.getCode(),
                department.getName(),
                department.isActive(),
                department.isDefaultTriage(),
                department.getVersion(),
                department.getCreatedAt(),
                department.getUpdatedAt());
    }

    private static DepartmentMemberResponse toMemberResponse(DepartmentMember member) {
        return new DepartmentMemberResponse(
                member.getId(),
                member.getDepartment().getId(),
                member.getUser().getId(),
                member.getUser().getEmail(),
                member.getUser().getDisplayName(),
                member.isActive(),
                member.getVersion(),
                member.getCreatedAt(),
                member.getUpdatedAt());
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
