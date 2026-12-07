package com.ajoring.api.account.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Amount and narration for a deposit or withdrawal. */
public record MoneyRequest(
        @NotNull
        @DecimalMin(value = "0.01", message = "amount must be positive")
        @Digits(integer = 17, fraction = 2, message = "amount has at most 2 decimal places")
        BigDecimal amount,

        @Size(max = 255) String narration
) {
}
