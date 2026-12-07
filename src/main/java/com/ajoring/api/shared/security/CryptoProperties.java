package com.ajoring.api.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Application-level encryption key (base64 of 16/24/32 bytes), from {@code app.crypto.secret}. */
@ConfigurationProperties(prefix = "app.crypto")
public record CryptoProperties(String secret) {
}
