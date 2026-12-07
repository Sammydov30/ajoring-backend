package com.ajoring.api.shared.error;

/**
 * Base class for all expected, domain-level failures (business rule violations).
 * It is unchecked so that throwing it inside a {@code @Transactional} method
 * rolls the transaction back. The {@link GlobalExceptionHandler} turns it into
 * the standard RFC 9457 problem response.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
