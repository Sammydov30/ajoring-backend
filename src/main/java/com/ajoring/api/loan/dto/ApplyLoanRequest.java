package com.ajoring.api.loan.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * A member's loan application. The interest rate and method are set by policy,
 * not here — the applicant only chooses how much and for how long.
 */
public record ApplyLoanRequest(
        @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal principal,
        @Min(1) @Max(600) int termMonths,
        @Size(max = 255) String purpose
) {
}
