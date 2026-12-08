package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.BroadcastAudience;
import com.ajoring.api.notification.NotificationCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Staff composing a message to send to an audience. */
public record CreateBroadcastRequest(
        @NotBlank @Size(max = 160) String title,
        @NotBlank @Size(max = 2000) String body,
        @NotNull NotificationCategory category,
        @NotNull BroadcastAudience audience
) {
}
