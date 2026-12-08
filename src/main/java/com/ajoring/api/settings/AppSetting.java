package com.ajoring.api.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

/**
 * One persisted setting value. The key matches a {@link SettingKey}; type and
 * meaning come from that enum, so this row carries only the mutable value and
 * an audit of who last changed it.
 */
@Entity
@Table(name = "app_settings")
public class AppSetting {

    @Id
    @Column(nullable = false, length = 80)
    private String key;

    @Column(nullable = false)
    private String value;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected AppSetting() {
        // for JPA
    }

    private AppSetting(String key, String value, Long updatedBy) {
        this.key = key;
        this.value = value;
        this.updatedBy = updatedBy;
        this.updatedAt = OffsetDateTime.now();
    }

    /** A new setting row (used when a known key has no persisted value yet). */
    public static AppSetting of(String key, String value, Long updatedBy) {
        return new AppSetting(key, value, updatedBy);
    }

    public void change(String value, Long updatedBy) {
        this.value = value;
        this.updatedBy = updatedBy;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
