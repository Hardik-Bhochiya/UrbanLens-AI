package com.urbanlens.common;

import java.util.List;

public record ApiResponse<T>(boolean success, T data, ApiError error) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static ApiResponse<Void> failure(ErrorCode code) {
        return failure(code, List.of());
    }

    public static ApiResponse<Void> failure(ErrorCode code, List<ValidationIssue> issues) {
        return new ApiResponse<>(false, null, new ApiError(code, code.message(), List.copyOf(issues)));
    }
}
