package com.ajoring.api.loan;

/**
 * The loan lifecycle. A member APPLIES; staff (never the applicant — maker-checker)
 * APPROVES or REJECTS; an approved loan is DISBURSED (money leaves the co-op and a
 * repayment schedule is generated); it CLOSES when fully repaid. A member may
 * CANCEL only while still APPLIED.
 */
public enum LoanStatus {
    APPLIED,
    APPROVED,
    REJECTED,
    CANCELLED,
    DISBURSED,
    CLOSED
}
