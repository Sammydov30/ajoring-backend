package com.ajoring.api.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where uploaded files live, from {@code app.storage.*}. */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(String kycDir) {
}
