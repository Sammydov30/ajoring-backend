package com.ajoring.api.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Authentication settings, bound from {@code app.auth.*}. Business constants
 * live in configuration, never hard-coded.
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        String jwtSecret,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        int maxFailedAttempts,
        Duration lockDuration,
        int loginRateLimitPerMinute,
        Duration passwordResetTokenTtl
) {
}
