package com.ajoring.api.settings;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/**
 * The registry of known runtime settings: the single source of truth for each
 * setting's storage key, type, default and description. The database stores only
 * key/value; everything else (type, default, allowed values) lives here, so a
 * setting is documented and validated in one place.
 */
public enum SettingKey {

    PAYMENTS_ACTIVE_GATEWAY(
            "payments.active_gateway", SettingType.STRING, "PAYSTACK",
            "Active payment gateway for funding",
            Set.of("PAYSTACK", "FLUTTERWAVE", "MONNIFY", "NONE")),

    PAYMENTS_FUNDING_ENABLED(
            "payments.funding_enabled", SettingType.BOOLEAN, "false",
            "Allow members to fund their accounts via the active gateway", Set.of()),

    WITHDRAWALS_APPROVAL_REQUIRED(
            "withdrawals.approval_required", SettingType.BOOLEAN, "true",
            "Require admin approval for member withdrawal requests", Set.of()),

    WITHDRAWALS_AUTO_APPROVE_LIMIT(
            "withdrawals.auto_approve_limit", SettingType.DECIMAL, "0",
            "Auto-approve withdrawal requests at or below this amount (0 = never auto-approve)", Set.of()),

    BROADCASTS_BIRTHDAY_ENABLED(
            "broadcasts.birthday_enabled", SettingType.BOOLEAN, "false",
            "Automatically send a birthday greeting to members on their birthday", Set.of()),

    BROADCASTS_BIRTHDAY_MESSAGE(
            "broadcasts.birthday_message", SettingType.STRING,
            "Wishing you a wonderful birthday from everyone at AjoRing!",
            "The message body sent in the automatic birthday greeting", Set.of());

    private final String key;
    private final SettingType type;
    private final String defaultValue;
    private final String description;
    private final Set<String> allowedValues;

    SettingKey(String key, SettingType type, String defaultValue, String description, Set<String> allowedValues) {
        this.key = key;
        this.type = type;
        this.defaultValue = defaultValue;
        this.description = description;
        this.allowedValues = allowedValues;
    }

    public String key() {
        return key;
    }

    public SettingType type() {
        return type;
    }

    public String defaultValue() {
        return defaultValue;
    }

    public String description() {
        return description;
    }

    public Set<String> allowedValues() {
        return allowedValues;
    }

    /** Validates a candidate value against this setting's type and allowed set. */
    public void validate(String value) {
        type.validate(value, allowedValues);
    }

    public static Optional<SettingKey> fromKey(String key) {
        return Arrays.stream(values()).filter(k -> k.key.equals(key)).findFirst();
    }
}
