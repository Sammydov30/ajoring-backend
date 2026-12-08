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
 * Flutterwave (Standard checkout). Initialize returns a hosted payment link; the
 * amount is in naira. The webhook is authenticated by comparing the configured
 * secret hash to the {@code verif-hash} header (a shared secret, not an HMAC of
 * the body).
 */
@Component
public class FlutterwaveGateway implements PaymentGateway {

    private final PaymentProperties.Flutterwave config;

    public FlutterwaveGateway(PaymentProperties properties) {
        this.config = properties.flutterwave();
    }

    @Override
    public GatewayName name() {
        return GatewayName.FLUTTERWAVE;
    }

    @Override
    public boolean isConfigured() {
        return config != null && config.configured();
    }

    @Override
    public Init initialize(Context ctx) {
        try {
            JsonNode res = RestClient.create().post()
                    .uri(config.baseUrl() + "/v3/payments")
                    .header("Authorization", "Bearer " + config.secretKey())
                    .header("Content-Type", "application/json")
                    .body(Map.of(
                            "tx_ref", ctx.reference(),
                            "amount", ctx.amountNaira().toPlainString(),
                            "currency", "NGN",
                            "redirect_url", ctx.callbackUrl(),
                            "customer", Map.of("email", ctx.email())))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode data = res == null ? null : res.get("data");
            if (data == null || data.get("link") == null) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE, "Flutterwave did not return a payment link");
            }
            return new Init(data.get("link").asText(), data.path("id").asText(null));
        } catch (RestClientException e) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Could not start the Flutterwave payment");
        }
    }

    @Override
    public Event parseWebhook(String rawBody, Map<String, String> headers) {
        String signature = headers.get("verif-hash");
        if (!Signatures.matches(config.webhookSecret(), signature)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Invalid Flutterwave signature");
        }
        JsonNode root = Json.parse(rawBody);
        JsonNode data = root.path("data");
        if (data.isMissingNode()) {
            return null;
        }
        String reference = data.path("tx_ref").asText(null);
        boolean successful = "successful".equalsIgnoreCase(data.path("status").asText());
        BigDecimal amount = new BigDecimal(data.path("amount").asText("0"));
        return new Event(reference, successful, amount);
    }
}
