package com.ajoring.api.notification.dto;

import com.ajoring.api.notification.PushPlatform;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A device registering a push destination (Expo token, or a Web Push subscription JSON). */
public record RegisterPushTokenRequest(
        @NotNull PushPlatform platform,
        @NotBlank @Size(max = 4000) String token
) {
}
