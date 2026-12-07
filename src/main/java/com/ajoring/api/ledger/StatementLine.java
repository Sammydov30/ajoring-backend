package com.ajoring.api.ledger;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** One line of an account statement: a ledger entry enriched with its transfer's context. */
public record StatementLine(
        Long entryId,
        String reference,
        TransferType type,
        LedgerDirection direction,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String narration,
        OffsetDateTime postedAt
) {
}
