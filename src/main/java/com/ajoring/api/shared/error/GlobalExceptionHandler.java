package com.ajoring.api.shared.error;

import com.ajoring.api.shared.web.RequestIdFilter;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

/**
 * Translates every exception into the one standard error body (RFC 9457
 * ProblemDetail) with our extra fields: a stable {@code code}, the
 * {@code requestId}, and per-field {@code errors}. Controllers never catch
 * exceptions themselves; this is the single place error responses are shaped.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TYPE_PREFIX = "https://ajoring.example/errors/";

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException ex) {
        return problem(ex.code(), ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleBodyValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return problem(ErrorCode.VALIDATION_ERROR, "Validation failed", errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleParamValidation(ConstraintViolationException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getConstraintViolations().forEach(violation ->
                errors.put(violation.getPropertyPath().toString(), violation.getMessage()));
        return problem(ErrorCode.VALIDATION_ERROR, "Validation failed", errors);
    }

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex) {
        // A path or query parameter that cannot be converted to its declared type
        // (e.g. a non-UUID id such as "undefined") is a bad request from the client,
        // not a server error - so it is a 400, never a 500.
        Class<?> required = ex.getRequiredType();
        String expected = required != null ? required.getSimpleName() : "value";
        Map<String, String> errors = new HashMap<>();
        errors.put(ex.getName(), "must be a valid " + expected);
        return problem(ErrorCode.VALIDATION_ERROR, "Validation failed", errors);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        // Thrown by method-level @PreAuthorize (reaches MVC, not the security filter).
        return problem(ErrorCode.FORBIDDEN, "You do not have permission to perform this action", null);
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ProblemDetail handleNoResource(org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        // An unknown path (no controller mapping, no static resource) is a 404, not a
        // server error - otherwise a stale client or a typo looks like an outage.
        return problem(ErrorCode.NOT_FOUND, "No endpoint for " + ex.getResourcePath(), null);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(ErrorCode.INTERNAL, "An unexpected error occurred", null);
    }

    private ProblemDetail problem(ErrorCode code, String detail, Map<String, String> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.status().getReasonPhrase());
        problem.setType(URI.create(TYPE_PREFIX + code.name().toLowerCase().replace('_', '-')));
        problem.setProperty("code", code.name());
        problem.setProperty("requestId", MDC.get(RequestIdFilter.MDC_KEY));
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return problem;
    }
}
