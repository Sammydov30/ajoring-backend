package com.ajoring.api.loan;

import java.math.BigDecimal;
import java.util.List;

/**
 * The loan book at a glance: a breakdown by status plus book-wide totals. A
 * neutral read model the report module composes into its response.
 */
public record LoanPortfolio(
        List<LoanStatusTotals> byStatus,
        long totalLoans,
        BigDecimal principalDisbursed,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest
) {
}
