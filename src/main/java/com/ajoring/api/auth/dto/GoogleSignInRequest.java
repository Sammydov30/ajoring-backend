package com.ajoring.api.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** The Google ID token (JWT credential) a Google sign-in button yields. */
public record GoogleSignInRequest(
        @NotBlank String idToken
) {
}
