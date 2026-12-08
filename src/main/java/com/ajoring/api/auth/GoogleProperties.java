package com.ajoring.api.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Google sign-in settings, bound from {@code app.auth.google.*}. Sign-in is
 * inert until a client id is supplied: {@link #configured()} is then false and
 * the endpoint rejects attempts with a clear "not enabled" error. The client id
 * is the audience every Google ID token is verified against.
 */
@ConfigurationProperties(prefix = "app.auth.google")
public record GoogleProperties(
        String clientId,
        String certsUrl
) {

    public boolean configured() {
        return clientId != null && !clientId.isBlank();
    }
}
