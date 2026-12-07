package com.ajoring.api.shared.event;

/** Published when a user requests a password reset. Carries the raw token for the email link. */
public record PasswordResetRequestedEvent(Long userId, String email, String rawToken) {
}
