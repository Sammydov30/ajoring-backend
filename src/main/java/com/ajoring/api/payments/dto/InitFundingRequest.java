package com.ajoring.api.payments.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** A member's request to fund one of their accounts with {@code amount} via the active gateway. */
public record InitFundingRequest(
        @NotNull UUID accountPublicId,

        @NotNull
        @DecimalMin(value = "100.00", message = "amount must be at least 100")
        @Digits(integer = 17, fraction = 2, message = "amount has at most 2 decimal places")
        BigDecimal amount
) {
}
