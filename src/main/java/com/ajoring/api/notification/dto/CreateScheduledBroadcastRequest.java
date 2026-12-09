package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.BroadcastAudience;
import com.ajoring.api.notification.NotificationCategory;
import com.ajoring.api.notification.ScheduleType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Staff setting up a broadcast to send on a schedule. For {@code ONCE} supply
 * {@code sendOn}; for {@code ANNUAL} supply {@code month} and {@code day}. The
 * service validates that the fields match the chosen type.
 */
public record CreateScheduledBroadcastRequest(
        @NotBlank @Size(max = 160) String title,
        @NotBlank @Size(max = 2000) String body,
        @NotNull NotificationCategory category,
        @NotNull BroadcastAudience audience,
        @NotNull ScheduleType scheduleType,
        LocalDate sendOn,
        @Min(1) @Max(12) Integer month,
        @Min(1) @Max(31) Integer day
) {
}
