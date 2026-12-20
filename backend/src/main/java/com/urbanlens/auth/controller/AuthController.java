package com.urbanlens.auth.controller;

import com.urbanlens.auth.dto.AuthRequests.Login;
import com.urbanlens.auth.dto.AuthRequests.Refresh;
import com.urbanlens.auth.dto.AuthRequests.Register;
import com.urbanlens.auth.dto.AuthResponses.Tokens;
import com.urbanlens.auth.service.AccountService;
import com.urbanlens.auth.service.AuthService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.user.dto.UserProfile;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final AccountService accounts;

    public AuthController(AuthService auth, AccountService accounts) {
        this.auth = auth;
        this.accounts = accounts;
    }

    @PostMapping("/register")
    ResponseEntity<ApiResponse<UserProfile>> register(@Valid @RequestBody Register request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(accounts.register(request)));
    }

    @PostMapping("/login")
    ApiResponse<Tokens> login(@Valid @RequestBody Login request) {
        return ApiResponse.ok(auth.login(request));
    }

    @PostMapping("/refresh")
    ApiResponse<Tokens> refresh(@Valid @RequestBody Refresh request) {
        return ApiResponse.ok(auth.refresh(request.refreshToken())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_REFRESH_TOKEN)));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal AuthPrincipal actor) {
        auth.logout(actor);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    ApiResponse<UserProfile> me(@AuthenticationPrincipal AuthPrincipal actor) {
        return ApiResponse.ok(auth.me(actor));
    }
}
