package com.ajoring.api.loan;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Loan policy, bound from {@code app.loans.*}. These terms are set by the
 * institution, never by the applicant — in particular the interest rate, so a
 * member can never request a cheaper loan than policy allows.
 */
@ConfigurationProperties(prefix = "app.loans")
public record LoanProperties(
        /** Annual interest rate (percent) applied to new applications. */
        BigDecimal annualRatePercent,
        /** Smallest principal a member may apply for. */
        BigDecimal minPrincipal,
        /** Largest principal a member may apply for. */
        BigDecimal maxPrincipal,
        /** Shortest allowed term, in months. */
        int minTermMonths,
        /** Longest allowed term, in months. */
        int maxTermMonths
) {
}
