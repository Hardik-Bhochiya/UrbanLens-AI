package com.urbanlens.audit.controller;

import com.urbanlens.audit.dto.AuditEventResponse;
import com.urbanlens.audit.service.AuditService;
import com.urbanlens.common.ApiResponse;
import com.urbanlens.common.PageResponse;
import com.urbanlens.security.AuthPrincipal;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/audit-events")
public class AdminAuditController {
    private final AuditService audit;

    public AdminAuditController(AuditService audit) {
        this.audit = audit;
    }

    @GetMapping
    ApiResponse<PageResponse<AuditEventResponse>> list(@AuthenticationPrincipal AuthPrincipal actor,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) UUID targetId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(audit.list(actor, targetType, targetId, page, size));
    }
}
