package com.ajoring.api.account;

import java.math.BigDecimal;

/**
 * Summed balance of member accounts of one type, for the trial balance.
 * Populated by a JPQL aggregate, so field order and types match its
 * constructor expression.
 */
public record AccountTypeTotal(
        AccountType type,
        BigDecimal balance
) {
}
