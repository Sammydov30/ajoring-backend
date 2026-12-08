package com.ajoring.api.payments;

/** The lifecycle of a funding attempt. */
public enum FundingStatus {
    /** Initialized at the gateway; awaiting payment and the confirming webhook. */
    PENDING,
    /** Paid and credited to the member's account (exactly once). */
    SUCCESS,
    /** The gateway reported the payment failed. */
    FAILED
}
