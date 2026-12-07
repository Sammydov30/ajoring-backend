package com.ajoring.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Completes a password reset: the raw token from the email plus the new password. */
public record PasswordResetConfirmRequest(
        @NotBlank String token,

        @NotBlank @Size(min = 8, max = 72, message = "must be 8-72 characters")
        String newPassword
) {
}
