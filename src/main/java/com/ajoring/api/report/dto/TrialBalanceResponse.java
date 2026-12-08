package com.ajoring.api.report.dto;

import com.ajoring.api.account.TrialBalanceRow;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * A trial balance: every account line plus the column totals, which must be
 * equal. {@code balanced} is the independent ledger-invariant check
 * (total debits == total credits across every ledger entry).
 */
public record TrialBalanceResponse(
        List<TrialBalanceRow> lines,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        boolean balanced,
        OffsetDateTime generatedAt
) {
}
