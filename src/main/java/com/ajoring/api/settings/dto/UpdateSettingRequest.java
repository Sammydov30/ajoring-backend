package com.ajoring.api.settings.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateSettingRequest(
        @NotNull @Size(max = 2000) String value
) {
}
