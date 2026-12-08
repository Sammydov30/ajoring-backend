package com.ajoring.api.payments;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Paystack. Initialize returns a hosted checkout URL; the amount is sent in kobo
 * (naira x 100). The webhook is authenticated by an HMAC-SHA512 of the raw body
 * keyed with the secret key, in the {@code x-paystack-signature} header.
 */
@Component
public class PaystackGateway implements PaymentGateway {

    private final PaymentProperties.Paystack config;

    public PaystackGateway(PaymentProperties properties) {
        this.config = properties.paystack();
    }

    @Override
    public GatewayName name() {
        return GatewayName.PAYSTACK;
    }

    @Override
    public boolean isConfigured() {
        return config != null && config.configured();
    }

    @Override
    public Init initialize(Context ctx) {
        long kobo = ctx.amountNaira().movePointRight(2).longValueExact();
        try {
            JsonNode res = RestClient.create().post()
                    .uri(config.baseUrl() + "/transaction/initialize")
                    .header("Authorization", "Bearer " + config.secretKey())
                    .header("Content-Type", "application/json")
                    .body(Map.of(
                            "email", ctx.email(),
                            "amount", kobo,
                            "reference", ctx.reference(),
                            "callback_url", ctx.callbackUrl()))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode data = res == null ? null : res.get("data");
            if (data == null || data.get("authorization_url") == null) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE, "Paystack did not return a checkout URL");
            }
            return new Init(data.get("authorization_url").asText(),
                    data.path("reference").asText(ctx.reference()));
        } catch (RestClientException e) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Could not start the Paystack payment");
        }
    }

    @Override
    public Event parseWebhook(String rawBody, Map<String, String> headers) {
        String signature = headers.get("x-paystack-signature");
        String expected = Signatures.hmac("HmacSHA512", config.secretKey(), rawBody);
        if (!Signatures.matches(expected, signature)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Invalid Paystack signature");
        }
        JsonNode root = Json.parse(rawBody);
        if (!"charge.success".equals(root.path("event").asText())) {
            return null;
        }
        JsonNode data = root.path("data");
        String reference = data.path("reference").asText(null);
        boolean successful = "success".equals(data.path("status").asText());
        BigDecimal amount = new BigDecimal(data.path("amount").asLong()).movePointLeft(2);
        return new Event(reference, successful, amount);
    }
}
