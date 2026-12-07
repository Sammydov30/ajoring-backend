package com.ajoring.api.account.dto;

import com.ajoring.api.ledger.TransferType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** The outcome of a money operation: the transfer reference and the account's new balance. */
public record TransactionReceipt(
        String reference,
        TransferType type,
        BigDecimal amount,
        BigDecimal balance,
        OffsetDateTime postedAt
) {
}
