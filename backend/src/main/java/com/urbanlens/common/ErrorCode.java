package com.urbanlens.common;

public enum ErrorCode {
    INVALID_REQUEST("Invalid request"),
    MALFORMED_REQUEST("Request body is missing or malformed"),
    VALIDATION_FAILED("Request validation failed"),
    INVALID_CREDENTIALS("Invalid email, password or municipality access"),
    AUTHENTICATION_REQUIRED("A valid access token is required"),
    INVALID_REFRESH_TOKEN("Refresh token is invalid or no longer active"),
    EMAIL_ALREADY_REGISTERED("An account with this email already exists"),
    CONFLICT("Resource conflicts with existing state"),
    INVALID_GEOMETRY("Boundary geometry is invalid or outside the municipality"),
    INACTIVE_REFERENCE("Referenced resource is inactive"),
    IDEMPOTENCY_CONFLICT("Idempotency key was already used with a different request payload"),
    LOCATION_OUT_OF_BOUNDS("Reported location is outside the municipality boundary"),
    INVALID_COMPLAINT_STATE("Complaint is not in a valid state for this action"),
    INVALID_IMAGE("Uploaded image is invalid or exceeds configured limits"),
    STORAGE_ERROR("Object storage operation failed"),
    PAYLOAD_TOO_LARGE("Uploaded file exceeds the maximum allowed size"),
    ACCESS_DENIED("Access denied"),
    NOT_FOUND("Resource not found"),
    METHOD_NOT_ALLOWED("HTTP method not allowed"),
    UNSUPPORTED_MEDIA_TYPE("Unsupported media type"),
    INTERNAL_ERROR("Internal server error");

    private final String message;

    ErrorCode(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
