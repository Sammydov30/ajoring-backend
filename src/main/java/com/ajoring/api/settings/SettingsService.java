package com.ajoring.api.settings;

import com.ajoring.api.audit.AuditService;
import com.ajoring.api.settings.dto.AppSettingResponse;
import com.ajoring.api.settings.dto.SettingFlags;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.security.AuthPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Reads and updates admin-managed runtime settings. The public contract of the
 * settings module: other modules call the typed getters ({@link #bool},
 * {@link #decimal}, {@link #string}) to steer behaviour, never the repository.
 * A missing row falls back to the {@link SettingKey} default, so the app always
 * has a sane value even before the row is seeded.
 */
@Service
public class SettingsService {

    private final AppSettingRepository repository;
    private final AuditService audit;

    public SettingsService(AppSettingRepository repository, AuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    // --- typed getters (module API) ---

    @Transactional(readOnly = true)
    public String string(SettingKey key) {
        return repository.findByKey(key.key()).map(AppSetting::getValue).orElse(key.defaultValue());
    }

    @Transactional(readOnly = true)
    public boolean bool(SettingKey key) {
        return Boolean.parseBoolean(string(key));
    }

    @Transactional(readOnly = true)
    public BigDecimal decimal(SettingKey key) {
        return new BigDecimal(string(key));
    }

    // --- admin surface ---

    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<AppSettingResponse> all() {
        Map<String, String> stored = repository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(AppSetting::getKey, AppSetting::getValue));
        return java.util.Arrays.stream(SettingKey.values())
                .map(k -> new AppSettingResponse(
                        k.key(),
                        stored.getOrDefault(k.key(), k.defaultValue()),
                        k.type().name(),
                        k.description(),
                        k.allowedValues()))
                .toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public AppSettingResponse update(AuthPrincipal caller, String key, String value) {
        SettingKey known = SettingKey.fromKey(key)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Unknown setting: " + key));
        known.validate(value);

        AppSetting setting = repository.findByKey(key)
                .orElseGet(() -> AppSetting.of(key, known.defaultValue(), null));
        String before = setting.getValue();
        setting.change(value, caller.userId());
        repository.save(setting);

        audit.record(caller.userId(), "SETTING_UPDATE", "app_setting", null,
                Map.of("key", key, "value", before), Map.of("key", key, "value", value));
        return new AppSettingResponse(key, value, known.type().name(), known.description(), known.allowedValues());
    }

    @Transactional(readOnly = true)
    public SettingFlags flags() {
        return new SettingFlags(
                bool(SettingKey.PAYMENTS_FUNDING_ENABLED),
                string(SettingKey.PAYMENTS_ACTIVE_GATEWAY),
                bool(SettingKey.WITHDRAWALS_APPROVAL_REQUIRED));
    }
}
