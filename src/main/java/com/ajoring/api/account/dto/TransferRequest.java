package com.ajoring.api.account.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Move money from the caller's account to another member's account, by NUBAN. */
public record TransferRequest(
        @NotBlank
        @Pattern(regexp = "\\d{10}", message = "destination account number must be 10 digits")
        String toAccountNo,

        @NotNull
        @DecimalMin(value = "0.01", message = "amount must be positive")
        @Digits(integer = 17, fraction = 2, message = "amount has at most 2 decimal places")
        BigDecimal amount,

        @Size(max = 255) String narration
) {
}
