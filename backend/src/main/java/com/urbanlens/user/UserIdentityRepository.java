package com.urbanlens.user;

import com.urbanlens.department.entity.DepartmentMember;
import com.urbanlens.department.repository.DepartmentJpaRepository;
import com.urbanlens.department.repository.DepartmentMemberJpaRepository;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.security.Role;
import com.urbanlens.user.dto.UserProfile;
import com.urbanlens.user.entity.UserAccount;
import com.urbanlens.user.entity.UserRole;
import com.urbanlens.user.repository.RoleJpaRepository;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import com.urbanlens.user.repository.UserRoleJpaRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
public class UserIdentityRepository {
    private static final String ACTIVE_STATUS = "active";
    private static final String EMAIL_UNIQUE_CONSTRAINT = "users_email_key";

    private final UserAccountJpaRepository users;
    private final MunicipalityJpaRepository municipalities;
    private final DepartmentJpaRepository departments;
    private final DepartmentMemberJpaRepository departmentMembers;
    private final RoleJpaRepository roles;
    private final UserRoleJpaRepository userRoles;
    private final String configuredMunicipalityCode;

    public UserIdentityRepository(UserAccountJpaRepository users, MunicipalityJpaRepository municipalities,
            DepartmentJpaRepository departments, DepartmentMemberJpaRepository departmentMembers,
            RoleJpaRepository roles, UserRoleJpaRepository userRoles,
            @Value("${urbanlens.municipality.code:}") String configuredMunicipalityCode) {
        this.users = users;
        this.municipalities = municipalities;
        this.departments = departments;
        this.departmentMembers = departmentMembers;
        this.roles = roles;
        this.userRoles = userRoles;
        this.configuredMunicipalityCode = configuredMunicipalityCode == null ? "" : configuredMunicipalityCode.strip();
    }

    public Optional<Credentials> findActiveCredentials(String email) {
        return users.findByEmailAndStatusAndPasswordHashIsNotNull(email, ACTIVE_STATUS)
                .map(user -> new Credentials(user.getId(), user.getEmail(), user.getPasswordHash()));
    }

    public Optional<UUID> activeMunicipality() {
        if (!configuredMunicipalityCode.isEmpty()) {
            return municipalities.findByCodeAndActiveTrue(configuredMunicipalityCode).map(Municipality::getId);
        }
        List<Municipality> active = municipalities.findAllByActiveTrue();
        if (active.size() > 1) {
            throw new IllegalStateException(
                    "Multiple active municipalities found; configure urbanlens.municipality.code");
        }
        return active.stream().findFirst().map(Municipality::getId);
    }

    public Optional<UUID> activeMunicipality(String code) {
        return municipalities.findByCodeAndActiveTrue(code).map(Municipality::getId);
    }

    public boolean lockActiveAccount(UUID userId) {
        return users.findActiveWithPasswordForShare(userId).isPresent();
    }

    public boolean lockActiveDepartment(UUID municipalityId, UUID departmentId) {
        return departments.findActiveForShare(municipalityId, departmentId).isPresent();
    }

    public Optional<UUID> insertUser(String email, String displayName, String passwordHash) {
        if (users.existsByEmail(email)) {
            return Optional.empty();
        }
        try {
            var saved = users.saveAndFlush(new UserAccount(email, displayName, passwordHash, ACTIVE_STATUS));
            return Optional.of(saved.getId());
        } catch (DataIntegrityViolationException exception) {
            if (isEmailUniqueViolation(exception)) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    public void grantRole(UUID municipalityId, UUID userId, Role role) {
        var roleEntity = roles.findByCode(role.databaseCode())
                .orElseThrow(() -> new IllegalStateException("Required role definition is missing"));
        userRoles.saveAndFlush(new UserRole(
                municipalities.getReferenceById(municipalityId),
                users.getReferenceById(userId),
                roleEntity));
    }

    public void addDepartmentMember(UUID departmentId, UUID userId) {
        departmentMembers.saveAndFlush(new DepartmentMember(
                departments.getReferenceById(departmentId),
                users.getReferenceById(userId)));
    }

    public Optional<UserProfile> findActiveMember(UUID userId, UUID municipalityId) {
        var headerOpt = users.findActiveMemberHeader(userId, municipalityId);
        if (headerOpt.isEmpty()) {
            return Optional.empty();
        }
        var header = headerOpt.get();
        Set<String> roleCodes = Set.copyOf(userRoles.findActiveRoleCodes(userId, municipalityId));
        if (roleCodes.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> activeDepartments = Set.copyOf(departmentMembers.findActiveDepartmentIds(userId, municipalityId));
        var grantedRoles = EnumSet.noneOf(Role.class);
        for (Role role : Role.values()) {
            if (roleCodes.contains(role.databaseCode()) && (role != Role.OFFICER || !activeDepartments.isEmpty())) {
                grantedRoles.add(role);
            }
        }
        if (grantedRoles.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new UserProfile(header.userId(), header.email(), header.displayName(),
                header.municipalityId(), header.municipalityCode(), Set.copyOf(grantedRoles),
                grantedRoles.contains(Role.OFFICER) ? activeDepartments : Set.of()));
    }

    public boolean changeManagedStatus(UUID municipalityId, UUID adminId, UUID targetId, String status) {
        return users.changeManagedStatus(municipalityId, adminId, targetId, status) == 1;
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean isEmailUniqueViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String constraint = violation.getConstraintName();
                if (constraint != null && (constraint.equals(EMAIL_UNIQUE_CONSTRAINT)
                        || constraint.endsWith("." + EMAIL_UNIQUE_CONSTRAINT))) {
                    return true;
                }
            }
            cause = cause.getCause();
        }
        return false;
    }

    public record Credentials(UUID userId, String email, String passwordHash) {
        @Override
        public String toString() {
            return "Credentials[redacted]";
        }
    }
}
