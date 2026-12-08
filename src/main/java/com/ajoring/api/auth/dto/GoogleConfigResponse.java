package com.ajoring.api.auth.dto;

/**
 * Public Google sign-in config the apps need to render the Google button:
 * whether it is enabled and, if so, the OAuth client id (a public value). The
 * client id is null when sign-in is not configured, so the apps hide the button.
 */
public record GoogleConfigResponse(boolean enabled, String clientId) {
}
