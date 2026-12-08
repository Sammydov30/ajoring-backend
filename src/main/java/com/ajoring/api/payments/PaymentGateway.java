package com.ajoring.api.payments;

import java.math.BigDecimal;
import java.util.Map;

/**
 * A payment gateway, behind one normalized contract so the rest of the app never
 * depends on a specific provider. Each implementation speaks its provider's API
 * for {@link #initialize} and verifies and normalizes its webhook in
 * {@link #parseWebhook}. The active provider is chosen at runtime from the
 * {@code payments.active_gateway} setting (see {@link PaymentGatewayRegistry}).
 */
public interface PaymentGateway {

    GatewayName name();

    /** True once the provider's keys are configured; false leaves funding unavailable for it. */
    boolean isConfigured();

    /** Start a payment at the provider and return where to send the member and the provider's own reference. */
    Init initialize(Context ctx);

    /**
     * Verify the webhook's signature and normalize it. Implementations throw a
     * FORBIDDEN BusinessException when the signature does not match. Returns null
     * when the payload is well-formed and authentic but not a payment event the
     * app cares about.
     */
    Event parseWebhook(String rawBody, Map<String, String> headers);

    /** What {@link #initialize} needs: our reference, the amount, and the paying member's email. */
    record Context(String reference, BigDecimal amountNaira, String email, String callbackUrl) {
    }

    /** What {@link #initialize} returns: the hosted checkout URL and the provider's reference. */
    record Init(String authorizationUrl, String gatewayReference) {
    }

    /** A normalized webhook event, keyed by our own reference. */
    record Event(String reference, boolean successful, BigDecimal amountNaira) {
    }
}
