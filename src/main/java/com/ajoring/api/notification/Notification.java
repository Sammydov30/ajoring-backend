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

/** A record of one notification the system attempted to send (email or SMS). */
@Entity
@Table(name = "notifications")
public class Notification {

    public enum Channel { EMAIL, SMS }

    public enum Status { SENT, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Channel channel;

    @Column(nullable = false)
    private String recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column
    private String subject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;

    @Column(length = 500)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "sent_at")
    private OffsetDateTime sentAt;

    protected Notification() {
        // for JPA
    }

    private Notification(Long userId, Channel channel, String recipient, NotificationType type, String subject) {
        this.userId = userId;
        this.channel = channel;
        this.recipient = recipient;
        this.type = type;
        this.subject = subject;
    }

    public static Notification of(Long userId, Channel channel, String recipient,
                                  NotificationType type, String subject) {
        return new Notification(userId, channel, recipient, type, subject);
    }

    @PrePersist
    void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }

    public void markSent() {
        this.status = Status.SENT;
        this.sentAt = OffsetDateTime.now();
    }

    public void markFailed(String error) {
        this.status = Status.FAILED;
        this.error = error != null && error.length() > 500 ? error.substring(0, 500) : error;
    }

    public Long getId() {
        return id;
    }
}
