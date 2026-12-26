package com.urbanlens.common;

import jakarta.persistence.OptimisticLockException;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.Errors;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    @Nullable
    protected ResponseEntity<Object> handleExceptionInternal(@NonNull Exception exception, @Nullable Object body,
            @NonNull HttpHeaders headers, @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        if (status.is5xxServerError()) {
            logFailure(exception);
            return super.handleExceptionInternal(exception, ApiResponse.failure(ErrorCode.INTERNAL_ERROR),
                    headers, status, request);
        }

        ApiResponse<Void> response = switch (exception) {
            case MethodArgumentNotValidException invalid -> ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                    validationIssues(bindingIssues(invalid.getBindingResult())));
            case HandlerMethodValidationException invalid -> ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                    validationIssues(invalid.getParameterValidationResults().stream().flatMap(result -> {
                        if (result instanceof ParameterErrors errors) {
                            return bindingIssues(errors);
                        }
                        String parameter = result.getMethodParameter().getParameterName();
                        return result.getResolvableErrors().stream().map(error -> {
                            String[] codes = error.getCodes();
                            String constraint = codes == null || codes.length == 0 ? null : codes[codes.length - 1];
                            return issue(parameter, constraint);
                        });
                    })));
            case HttpMessageNotReadableException ignored -> ApiResponse.failure(ErrorCode.MALFORMED_REQUEST);
            case MaxUploadSizeExceededException ignored -> ApiResponse.failure(ErrorCode.PAYLOAD_TOO_LARGE);
            default -> ApiResponse.failure(errorCode(status));
        };
        return super.handleExceptionInternal(exception, response, headers, status, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiResponse<Void>> accessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.failure(ErrorCode.ACCESS_DENIED));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse<Void>> apiError(ApiException exception) {
        return ResponseEntity.status(exception.status()).body(exception.response());
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    ResponseEntity<ApiResponse<Void>> optimisticLockConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.failure(ErrorCode.CONFLICT));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> unexpected(Exception exception) {
        logFailure(exception);
        return ResponseEntity.internalServerError().body(ApiResponse.failure(ErrorCode.INTERNAL_ERROR));
    }

    private static Stream<ValidationIssue> bindingIssues(Errors errors) {
        return Stream.concat(
                errors.getFieldErrors().stream().map(error -> issue(error.getField(), error.getCode())),
                errors.getGlobalErrors().stream().map(error -> issue("$", error.getCode())));
    }

    private static List<ValidationIssue> validationIssues(Stream<ValidationIssue> issues) {
        return issues.distinct().toList();
    }

    private static ValidationIssue issue(String field, String constraint) {
        return new ValidationIssue(field == null ? "$" : field,
                constraint == null ? "Invalid" : constraint);
    }

    private static ErrorCode errorCode(HttpStatusCode status) {
        return switch (status.value()) {
            case 403 -> ErrorCode.ACCESS_DENIED;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default -> ErrorCode.INVALID_REQUEST;
        };
    }

    private static void logFailure(Exception exception) {
        log.atError().addKeyValue("exceptionType", exception.getClass().getSimpleName())
                .log("Request failed unexpectedly");
    }
}
