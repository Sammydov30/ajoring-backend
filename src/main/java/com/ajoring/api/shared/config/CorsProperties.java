package com.ajoring.api.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Allowed browser origins, bound from {@code app.cors.allowed-origins}. */
@ConfigurationProperties(prefix = "app.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
