package com.ajoring.api.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Push configuration, bound from {@code app.push.*}. Expo (mobile) needs no
 * server credentials - its push service is free and keyless - so it defaults on.
 * Web Push (VAPID) is off until a keypair is supplied.
 */
@ConfigurationProperties(prefix = "app.push")
public record PushProperties(
        Expo expo,
        Web web
) {

    public record Expo(boolean enabled, String baseUrl) {
    }

    public record Web(boolean enabled, String publicKey, String privateKey, String subject) {
        public boolean configured() {
            return enabled
                    && publicKey != null && !publicKey.isBlank()
                    && privateKey != null && !privateKey.isBlank();
        }
    }
}
