package com.ajoring.api.withdrawal;

/** The lifecycle of a member withdrawal request. */
public enum WithdrawalStatus {
    /** Awaiting a staff decision. No money has moved. */
    PENDING,
    /** Settled: the WITHDRAWAL transfer has posted (straight-through, auto, or staff-approved). */
    APPROVED,
    /** Declined by staff, with a reason. No money moved. */
    REJECTED,
    /** Withdrawn by the member before a decision. No money moved. */
    CANCELLED
}
