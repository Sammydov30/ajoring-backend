package com.ajoring.api.shared.error;

/** Thrown when a requested resource does not exist (maps to 404). */
public class NotFoundException extends BusinessException {

    public NotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}
