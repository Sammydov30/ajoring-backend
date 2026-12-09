package com.ajoring.api.loan.dto;

import com.ajoring.api.loan.InterestMethod;
import com.ajoring.api.loan.LoanStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A loan and (when it has one) its repayment schedule. The schedule is present
 * once the loan is disbursed; before that it is empty.
 */
public record LoanResponse(
        Long id,
        UUID publicId,
        String loanNo,
        Long memberId,
        Long accountId,
        BigDecimal principal,
        BigDecimal annualRatePercent,
        int termMonths,
        InterestMethod interestMethod,
        String purpose,
        LoanStatus status,
        BigDecimal totalInterest,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest,
        BigDecimal totalOutstanding,
        String rejectionReason,
        OffsetDateTime disbursedAt,
        OffsetDateTime closedAt,
        OffsetDateTime createdAt,
        List<LoanInstallmentResponse> schedule
) {
}
