package com.ajoring.api.ledger;

import com.ajoring.api.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * One line of a member's cross-account transaction history: a ledger entry
 * enriched with its transfer context and the account it hit. Populated by a JPQL
 * constructor expression, so field order and types match the query.
 */
public record MemberTransaction(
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
