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

import java.time.OffsetDateTime;

/** A message staff sent to an audience: the record of what went out, to how many, and by whom. */
@Entity
@Table(name = "broadcasts")
public class Broadcast {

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

    @Column(name = "recipient_count", nullable = false)
    private int recipientCount;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Broadcast() {
        // for JPA
    }

    private Broadcast(String title, String body, NotificationCategory category,
                      BroadcastAudience audience, int recipientCount, Long createdBy) {
        this.title = title;
        this.body = body;
        this.category = category;
        this.audience = audience;
        this.recipientCount = recipientCount;
        this.createdBy = createdBy;
    }

    public static Broadcast of(String title, String body, NotificationCategory category,
                               BroadcastAudience audience, int recipientCount, Long createdBy) {
        return new Broadcast(title, body, category, audience, recipientCount, createdBy);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) this.createdAt = OffsetDateTime.now();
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

    public int getRecipientCount() {
        return recipientCount;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
