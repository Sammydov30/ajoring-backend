package com.ajoring.api.shared.error;

/** Thrown on a state conflict: duplicate, version clash, frozen resource (maps to 409). */
public class ConflictException extends BusinessException {

    public ConflictException(String message) {
        super(ErrorCode.CONFLICT, message);
    }
}
