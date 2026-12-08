package com.ajoring.api.ledger;

import com.ajoring.api.account.AccountType;

import java.math.BigDecimal;

/**
 * Journal totals for one GL account, from a JPQL aggregate. Field order and
 * types match the query's constructor expression.
 */
public record GlTrialLine(
        AccountType type,
        String accountNo,
        BigDecimal debit,
        BigDecimal credit
) {
}
