package com.urbanlens.common;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final ErrorCode code;
    private final List<ValidationIssue> issues;

    public ApiException(HttpStatus status, ErrorCode code) {
        this(status, code, List.of());
    }

    public ApiException(HttpStatus status, ErrorCode code, List<ValidationIssue> issues) {
        super(code.message());
        this.status = status;
        this.code = code;
        this.issues = List.copyOf(issues);
    }

    @NonNull
    public HttpStatus status() {
        return status;
    }

    public ApiResponse<Void> response() {
        return ApiResponse.failure(code, issues);
    }
}
