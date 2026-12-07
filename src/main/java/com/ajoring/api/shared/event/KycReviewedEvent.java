package com.ajoring.api.shared.event;

/** Published when a member's KYC is approved or rejected. Consumed by the notification module. */
public record KycReviewedEvent(Long userId, String email, String phone, boolean approved, String reason) {
}
