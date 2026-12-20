package com.urbanlens.common;

import java.util.List;

public record ApiError(ErrorCode code, String message, List<ValidationIssue> validationErrors) {
}
