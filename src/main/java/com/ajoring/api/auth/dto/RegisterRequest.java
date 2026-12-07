package com.ajoring.api.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email String email,

        @Pattern(regexp = "^$|^\\+?[0-9]{7,15}$", message = "must be a valid phone number")
        String phone,

        @NotBlank @Size(min = 8, max = 72, message = "must be 8-72 characters")
        String password
) {
}
