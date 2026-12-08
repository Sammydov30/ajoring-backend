package com.ajoring.api.ledger;

import com.ajoring.api.account.AccountType;

import java.math.BigDecimal;

/**
 * Journal totals for all member accounts of one type, from a JPQL aggregate.
 * Field order and types match the query's constructor expression.
 */
public record MemberTrialLine(
        AccountType type,
        BigDecimal debit,
        BigDecimal credit
) {
}
