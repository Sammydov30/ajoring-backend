package com.ajoring.api.account;

import java.math.BigDecimal;

/**
 * One line of the trial balance: an account (or an aggregate of member accounts
 * of a type) with its balance split into a debit and a credit column. Exactly
 * one column is non-zero. Across all rows the two columns sum equal, because the
 * ledger keeps total debits equal to total credits.
 */
public record TrialBalanceRow(
        String account,
        boolean generalLedger,
        BigDecimal debit,
        BigDecimal credit
) {
}
