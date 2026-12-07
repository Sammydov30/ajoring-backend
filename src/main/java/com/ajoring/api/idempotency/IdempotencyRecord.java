package com.ajoring.api.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

/**
 * A completed, replayable response for one (user, Idempotency-Key). Only
 * successful outcomes are stored; the row and the work it describes are written
 * in the same transaction, so the UNIQUE (user_id, idem_key) constraint lets a
 * key commit exactly once.
 */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "idem_key", nullable = false, length = 120)
    private String key;

    @Column(nullable = false, length = 60)
    private String scope;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(name = "response_status", nullable = false)
    private short responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body", nullable = false)
    private String responseBody;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected IdempotencyRecord() {
        // for JPA
    }

    private IdempotencyRecord(Long userId, String key, String scope, String fingerprint,
                              short responseStatus, String responseBody) {
        this.userId = userId;
        this.key = key;
        this.scope = scope;
        this.fingerprint = fingerprint;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
    }

    public static IdempotencyRecord of(Long userId, String key, String scope, String fingerprint,
                                       int responseStatus, String responseBody) {
        return new IdempotencyRecord(userId, key, scope, fingerprint, (short) responseStatus, responseBody);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public short getResponseStatus() {
        return responseStatus;
    }

    public String getResponseBody() {
        return responseBody;
    }
}
