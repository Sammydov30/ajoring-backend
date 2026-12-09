package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.BroadcastAudience;
import com.ajoring.api.notification.NotificationCategory;
import com.ajoring.api.notification.ScheduleType;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** A broadcast that fires itself on a schedule, for the staff management view. */
public record ScheduledBroadcastResponse(
        Long id,
        String title,
        String body,
        NotificationCategory category,
        BroadcastAudience audience,
        ScheduleType scheduleType,
        LocalDate sendOn,
        Integer sendMonth,
        Integer sendDay,
        boolean active,
        LocalDate lastSentOn,
        OffsetDateTime createdAt
) {
}
