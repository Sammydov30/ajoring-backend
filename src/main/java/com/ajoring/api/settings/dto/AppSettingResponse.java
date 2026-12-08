package com.ajoring.api.settings.dto;

import java.util.Set;

/**
 * One setting for the admin settings screen: its key, current value, type,
 * human description and (for constrained settings) the allowed values so the UI
 * can render the right control.
 */
public record AppSettingResponse(
        String key,
        String value,
        String type,
        String description,
        Set<String> allowedValues
) {
}
