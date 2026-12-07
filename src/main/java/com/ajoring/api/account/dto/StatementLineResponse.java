package com.ajoring.api.account.dto;

import com.ajoring.api.ledger.LedgerDirection;
import com.ajoring.api.ledger.TransferType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record StatementLineResponse(
        String reference,
        TransferType type,
        LedgerDirection direction,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String narration,
        OffsetDateTime postedAt
) {
}
