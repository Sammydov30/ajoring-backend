package com.ajoring.api.payments;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Monnify. Initialize first logs in with HTTP Basic (api key / secret key) to
 * obtain a bearer token, then initializes the transaction and returns the hosted
 * checkout URL; the amount is in naira. The webhook is authenticated by an
 * HMAC-SHA512 of the raw body keyed with the secret key, in the
 * {@code monnify-signature} header.
 */
@Component
public class MonnifyGateway implements PaymentGateway {

    private final PaymentProperties.Monnify config;

    public MonnifyGateway(PaymentProperties properties) {
        this.config = properties.monnify();
    }

    @Override
    public GatewayName name() {
        return GatewayName.MONNIFY;
    }

    @Override
    public boolean isConfigured() {
        return config != null && config.configured();
    }

    @Override
    public Init initialize(Context ctx) {
        try {
            String token = login();
            JsonNode res = RestClient.create().post()
                    .uri(config.baseUrl() + "/api/v1/merchant/transactions/init-transaction")
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .body(Map.of(
                            "amount", ctx.amountNaira().toPlainString(),
                            "customerName", ctx.email(),
                            "customerEmail", ctx.email(),
                            "paymentReference", ctx.reference(),
                            "paymentDescription", "AjoRing account funding",
                            "currencyCode", "NGN",
                            "contractCode", config.contractCode(),
                            "redirectUrl", ctx.callbackUrl()))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode body = res == null ? null : res.get("responseBody");
            if (body == null || body.get("checkoutUrl") == null) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE, "Monnify did not return a checkout URL");
            }
            return new Init(body.get("checkoutUrl").asText(),
                    body.path("transactionReference").asText(null));
        } catch (RestClientException e) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Could not start the Monnify payment");
        }
    }

    private String login() {
        String basic = Base64.getEncoder().encodeToString(
                (config.apiKey() + ":" + config.secretKey()).getBytes(StandardCharsets.UTF_8));
        JsonNode res = RestClient.create().post()
                .uri(config.baseUrl() + "/api/v1/auth/login")
                .header("Authorization", "Basic " + basic)
                .retrieve()
                .body(JsonNode.class);
        JsonNode token = res == null ? null : res.path("responseBody").get("accessToken");
        if (token == null) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Could not authenticate with Monnify");
        }
        return token.asText();
    }

    @Override
    public Event parseWebhook(String rawBody, Map<String, String> headers) {
        String signature = headers.get("monnify-signature");
        String expected = Signatures.hmac("HmacSHA512", config.secretKey(), rawBody);
        if (!Signatures.matches(expected, signature)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Invalid Monnify signature");
        }
        JsonNode root = Json.parse(rawBody);
        JsonNode data = root.path("eventData");
        if (data.isMissingNode()) {
            return null;
        }
        String reference = data.path("paymentReference").asText(null);
        boolean successful = "PAID".equalsIgnoreCase(data.path("paymentStatus").asText());
        BigDecimal amount = new BigDecimal(data.path("amountPaid").asText("0"));
        return new Event(reference, successful, amount);
    }
}
