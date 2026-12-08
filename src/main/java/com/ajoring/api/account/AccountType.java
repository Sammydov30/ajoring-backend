package com.ajoring.api.account;

/**
 * Account kinds. Member accounts belong to a member and may never go negative;
 * internal general-ledger (GL) accounts have no member and may run negative, as
 * they mirror the aggregate of member balances.
 */
public enum AccountType {
    SAVINGS(true),
    SHARES(true),
    LOAN(true),
    GL_CASH(false),
    GL_SHARE_CAPITAL(false),
    GL_INTEREST_INCOME(false),
    GL_LOAN_PRINCIPAL(false),
    GL_SUSPENSE(false);

    private final boolean member;

    AccountType(boolean member) {
        this.member = member;
    }

    /** True for accounts owned by a member (as opposed to internal GL accounts). */
    public boolean isMemberAccount() {
        return member;
    }

    public boolean isGeneralLedger() {
        return !member;
    }
}
