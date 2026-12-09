package com.ajoring.api.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * A broadcast set up to send itself on a schedule: once on {@code sendOn}, or
 * every year on {@code sendMonth}/{@code sendDay}. The daily job asks {@link
 * #isDue(LocalDate)} which ones to fire, dispatches them, and calls {@link
 * #markSent(LocalDate)} so a one-off never repeats and an annual one fires at
 * most once per year. Deactivating it ({@code active=false}) pauses it without
 * losing the definition.
 */
@Entity
@Table(name = "scheduled_broadcasts")
public class ScheduledBroadcast {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(nullable = false, length = 2000)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BroadcastAudience audience;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_type", nullable = false, length = 10)
    private ScheduleType scheduleType;

    @Column(name = "send_on")
    private LocalDate sendOn;

    @Column(name = "send_month")
    private Integer sendMonth;

    @Column(name = "send_day")
    private Integer sendDay;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "last_sent_on")
    private LocalDate lastSentOn;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ScheduledBroadcast() {
        // for JPA
    }

    private ScheduledBroadcast(String title, String body, NotificationCategory category,
                               BroadcastAudience audience, ScheduleType scheduleType,
                               LocalDate sendOn, Integer sendMonth, Integer sendDay, Long createdBy) {
        this.title = title;
        this.body = body;
        this.category = category;
        this.audience = audience;
        this.scheduleType = scheduleType;
        this.sendOn = sendOn;
        this.sendMonth = sendMonth;
        this.sendDay = sendDay;
        this.createdBy = createdBy;
        this.active = true;
    }

    public static ScheduledBroadcast once(String title, String body, NotificationCategory category,
                                          BroadcastAudience audience, LocalDate sendOn, Long createdBy) {
        return new ScheduledBroadcast(title, body, category, audience, ScheduleType.ONCE,
                sendOn, null, null, createdBy);
    }

    public static ScheduledBroadcast annual(String title, String body, NotificationCategory category,
                                            BroadcastAudience audience, int month, int day, Long createdBy) {
        return new ScheduledBroadcast(title, body, category, audience, ScheduleType.ANNUAL,
                null, month, day, createdBy);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) this.createdAt = OffsetDateTime.now();
    }

    /** Whether this broadcast should fire on {@code today} (and has not already). */
    public boolean isDue(LocalDate today) {
        if (!active) {
            return false;
        }
        return switch (scheduleType) {
            case ONCE -> lastSentOn == null && sendOn != null && !sendOn.isAfter(today);
            case ANNUAL -> sendMonth != null && sendDay != null
                    && today.getMonthValue() == sendMonth && today.getDayOfMonth() == sendDay
                    && (lastSentOn == null || lastSentOn.getYear() < today.getYear());
        };
    }

    public void markSent(LocalDate on) {
        this.lastSentOn = on;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public NotificationCategory getCategory() {
        return category;
    }

    public BroadcastAudience getAudience() {
        return audience;
    }

    public ScheduleType getScheduleType() {
        return scheduleType;
    }

    public LocalDate getSendOn() {
        return sendOn;
    }

    public Integer getSendMonth() {
        return sendMonth;
    }

    public Integer getSendDay() {
        return sendDay;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDate getLastSentOn() {
        return lastSentOn;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
