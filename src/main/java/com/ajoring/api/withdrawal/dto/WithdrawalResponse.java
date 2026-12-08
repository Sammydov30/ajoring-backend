package com.ajoring.api.withdrawal.dto;

import com.ajoring.api.withdrawal.WithdrawalStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** A withdrawal request as returned to members and staff. */
public record WithdrawalResponse(
        Long id,
        String requestNo,
        Long memberId,
        Long accountId,
        String accountNo,
        BigDecimal amount,
        String narration,
        WithdrawalStatus status,
        boolean autoApproved,
        String transferReference,
        String rejectionReason,
        Long decidedBy,
        OffsetDateTime decidedAt,
        OffsetDateTime createdAt
) {
}
