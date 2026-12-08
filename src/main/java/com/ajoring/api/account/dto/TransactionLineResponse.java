package com.ajoring.api.account.dto;

import com.ajoring.api.account.AccountType;
import com.ajoring.api.ledger.LedgerDirection;
import com.ajoring.api.ledger.TransferType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * One line of a member's combined transaction history, labelled with the account
 * it affected so a mixed-account list stays legible.
 */
public record TransactionLineResponse(
        String accountNo,
        AccountType accountType,
        String reference,
        TransferType type,
        LedgerDirection direction,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String narration,
        OffsetDateTime postedAt
) {
}
