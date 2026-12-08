package com.ajoring.api.loan;

import java.math.BigDecimal;

/**
 * Loan totals for one status, used by the admin loan-portfolio report. Populated
 * by a JPQL aggregate query, so the field order and types match its constructor
 * expression.
 */
public record LoanStatusTotals(
        LoanStatus status,
        long count,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest
) {
}
