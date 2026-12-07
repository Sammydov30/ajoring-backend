package com.ajoring.api.shared.event;

/** Published after a new user registers. Consumed by the notification module. */
public record UserRegisteredEvent(Long userId, String email, String phone) {
}
