package com.ajoring.api.withdrawal.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/** A member's request to withdraw {@code amount} from one of their own accounts. */
public record CreateWithdrawalRequest(
        @NotNull UUID accountPublicId,

        @NotNull
        @DecimalMin(value = "0.01", message = "amount must be positive")
        @Digits(integer = 17, fraction = 2, message = "amount has at most 2 decimal places")
        BigDecimal amount,

        @Size(max = 255) String narration
) {
}
