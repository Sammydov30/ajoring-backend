package com.ajoring.api.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Notification settings, bound from {@code app.notifications.*}. */
@ConfigurationProperties(prefix = "app.notifications")
public record NotificationProperties(
        boolean emailEnabled,
        boolean smsEnabled,
        String frontendBaseUrl,
        String mailFrom,
        String mailFromName
) {
}
