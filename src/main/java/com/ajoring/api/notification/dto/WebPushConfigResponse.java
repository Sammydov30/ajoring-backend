package com.ajoring.api.notification.dto;

/**
 * Web Push (VAPID) configuration the browser needs to subscribe: whether it is
 * enabled server-side and, if so, the VAPID public key to pass to the
 * PushManager. The public key is public by design; the private key never leaves
 * the server.
 */
public record WebPushConfigResponse(boolean enabled, String publicKey) {
}
