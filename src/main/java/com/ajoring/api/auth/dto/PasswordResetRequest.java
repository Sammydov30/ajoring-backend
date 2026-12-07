package com.ajoring.api.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Request to start a password reset. Always answered 202 regardless of whether the email exists. */
public record PasswordResetRequest(
        @NotBlank @Email String email
) {
}
