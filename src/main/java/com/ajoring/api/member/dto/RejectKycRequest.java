package com.ajoring.api.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectKycRequest(
        @NotBlank @Size(max = 255) String reason
) {
}
