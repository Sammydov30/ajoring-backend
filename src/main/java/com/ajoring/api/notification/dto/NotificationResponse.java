package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.NotificationCategory;

import java.time.OffsetDateTime;

/** One in-app notification as shown in a user's feed. */
public record NotificationResponse(
        Long id,
        String title,
        String body,
        NotificationCategory category,
        boolean read,
        OffsetDateTime createdAt
) {
}
