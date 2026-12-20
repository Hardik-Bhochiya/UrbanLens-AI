package com.urbanlens.auth.service;

import com.urbanlens.auth.dto.AuthRequests.CreateOfficer;
import com.urbanlens.auth.dto.AuthRequests.ManagedStatus;
import com.urbanlens.auth.dto.AuthRequests.Register;
import com.urbanlens.auth.repository.AuthSessionRepository;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.Role;
import com.urbanlens.user.UserIdentityRepository;
import com.urbanlens.user.dto.UserProfile;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final UserIdentityRepository users;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;

    public AccountService(UserIdentityRepository users, AuthSessionRepository sessions, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserProfile register(Register request) {
        UUID municipalityId = users.activeMunicipality(request.municipalityCode()).orElseThrow(AccountService::notFound);
        UUID userId = createAccount(request.email(), request.displayName(), request.password(), municipalityId, Role.CITIZEN);
        return profile(userId, municipalityId);
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public UserProfile createOfficer(AuthPrincipal actor, CreateOfficer request) {
        if (!users.lockActiveDepartment(actor.municipalityId(), request.departmentId())) {
            throw notFound();
        }
        UUID userId = createAccount(request.email(), request.displayName(), request.password(),
                actor.municipalityId(), Role.OFFICER);
        users.addDepartmentMember(request.departmentId(), userId);
        return profile(userId, actor.municipalityId());
    }

    @PreAuthorize("hasRole('ADMIN') and #actor == authentication.principal")
    @Transactional
    public void changeStatus(AuthPrincipal actor, UUID userId, ManagedStatus status) {
        if (!users.changeManagedStatus(actor.municipalityId(), actor.userId(), userId,
                status.name().toLowerCase(Locale.ROOT))) {
            throw notFound();
        }
        if (status == ManagedStatus.DISABLED) {
            sessions.revokeAll(userId);
        }
    }

    private UUID createAccount(String email, String name, String password, UUID municipalityId, Role role) {
        if (!AuthService.bcryptCompatible(password) || password.codePointCount(0, password.length()) < 12) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    List.of(new ValidationIssue("password", "InvalidPasswordLengthOrEncoding")));
        }
        UUID userId = users.insertUser(UserIdentityRepository.normalizeEmail(email), name.strip(),
                        passwordEncoder.encode(password))
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, ErrorCode.EMAIL_ALREADY_REGISTERED));
        users.grantRole(municipalityId, userId, role);
        return userId;
    }

    private UserProfile profile(UUID userId, UUID municipalityId) {
        return users.findActiveMember(userId, municipalityId)
                .orElseThrow(() -> new IllegalStateException("New account has no active municipal grant"));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND);
    }
}
