package com.ajoring.api.payments;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Payment-gateway configuration, bound from {@code app.payments.*}. Secrets come
 * from the environment and default to blank, so the app boots and runs without
 * any gateway configured; a gateway simply reports itself unconfigured until its
 * keys are supplied. {@code callbackUrl} is where the gateway sends the member's
 * browser back after checkout (a frontend route), not the server webhook.
 */
@ConfigurationProperties(prefix = "app.payments")
public record PaymentProperties(
        String callbackUrl,
        Paystack paystack,
        Flutterwave flutterwave,
        Monnify monnify
) {

    public record Paystack(String secretKey, String publicKey, String baseUrl) {
        public boolean configured() {
            return has(secretKey) && has(baseUrl);
        }
    }

    public record Flutterwave(String secretKey, String webhookSecret, String baseUrl) {
        public boolean configured() {
            return has(secretKey) && has(webhookSecret) && has(baseUrl);
        }
    }

    public record Monnify(String apiKey, String secretKey, String contractCode, String baseUrl) {
        public boolean configured() {
            return has(apiKey) && has(secretKey) && has(contractCode) && has(baseUrl);
        }
    }

    private static boolean has(String v) {
        return v != null && !v.isBlank();
    }
}
