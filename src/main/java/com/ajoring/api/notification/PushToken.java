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

/**
 * A device's push destination for a user: an Expo push token (mobile) or a Web
 * Push subscription (stored as its JSON, for the browser). A token is unique
 * across the table, so registering one already held just refreshes its owner.
 */
@Entity
@Table(name = "push_tokens")
public class PushToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PushPlatform platform;

    @Column(nullable = false, columnDefinition = "text")
    private String token;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "last_seen_at", nullable = false)
    private OffsetDateTime lastSeenAt;

    protected PushToken() {
        // for JPA
    }

    private PushToken(Long userId, PushPlatform platform, String token) {
        this.userId = userId;
        this.platform = platform;
        this.token = token;
    }

    public static PushToken of(Long userId, PushPlatform platform, String token) {
        return new PushToken(userId, platform, token);
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.lastSeenAt = now;
    }

    /** Re-point an existing token to this user and refresh its last-seen time. */
    public void refresh(Long userId) {
        this.userId = userId;
        this.lastSeenAt = OffsetDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public PushPlatform getPlatform() {
        return platform;
    }

    public String getToken() {
        return token;
    }
}
