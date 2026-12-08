package com.ajoring.api.loan.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The reason a loan officer rejects an application (shown to the member). */
public record RejectLoanRequest(
        @NotBlank @Size(max = 500) String reason
) {
}
