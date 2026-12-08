package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.BroadcastAudience;
import com.ajoring.api.notification.NotificationCategory;

import java.time.OffsetDateTime;

/** A sent broadcast, for the staff history view. */
public record BroadcastResponse(
        Long id,
        String title,
        String body,
        NotificationCategory category,
        BroadcastAudience audience,
        int recipientCount,
        OffsetDateTime createdAt
) {
}
