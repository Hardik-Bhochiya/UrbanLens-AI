package com.urbanlens.auth.controller;

import com.urbanlens.auth.dto.AuthRequests.ChangeStatus;
import com.urbanlens.auth.dto.AuthRequests.CreateOfficer;
import com.urbanlens.auth.service.AccountService;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.dto.UserProfile;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUsersController {
    private final AccountService accounts;

    public AdminUsersController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    ResponseEntity<ApiResponse<UserProfile>> create(@AuthenticationPrincipal AuthPrincipal actor,
            @Valid @RequestBody CreateOfficer request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(accounts.createOfficer(actor, request)));
    }

    @PatchMapping("/{id}/status")
    ResponseEntity<Void> changeStatus(@AuthenticationPrincipal AuthPrincipal actor,
            @PathVariable UUID id, @Valid @RequestBody ChangeStatus request) {
        accounts.changeStatus(actor, id, request.status());
        return ResponseEntity.noContent().build();
    }
}
