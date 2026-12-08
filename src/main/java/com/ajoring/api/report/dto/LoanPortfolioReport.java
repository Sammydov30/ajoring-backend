package com.ajoring.api.report.dto;

import com.ajoring.api.loan.LoanStatusTotals;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * The loan book at a glance: a breakdown by status plus book-wide totals of
 * principal disbursed and amounts still outstanding.
 */
public record LoanPortfolioReport(
        List<LoanStatusTotals> byStatus,
        long totalLoans,
        BigDecimal principalDisbursed,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest,
        OffsetDateTime generatedAt
) {
}
