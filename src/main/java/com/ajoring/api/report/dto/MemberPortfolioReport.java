package com.ajoring.api.report.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * The membership book at a glance: KYC counts and the aggregate member savings
 * and share balances held by the cooperative.
 */
public record MemberPortfolioReport(
        long totalMembers,
        long pendingKyc,
        long approvedKyc,
        long rejectedKyc,
        BigDecimal totalSavings,
        BigDecimal totalShares,
        OffsetDateTime generatedAt
) {
}
