package com.ajoring.api.withdrawal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The reason staff declines a withdrawal request (shown to the member). */
public record RejectWithdrawalRequest(
        @NotBlank @Size(max = 500) String reason
) {
}
