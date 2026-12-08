package com.ajoring.api.payments;

import com.ajoring.api.settings.SettingKey;
import com.ajoring.api.settings.SettingsService;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves which {@link PaymentGateway} to use. {@link #active()} reads the
 * admin-managed {@code payments.active_gateway} setting, so an admin switches
 * providers at runtime without a redeploy; {@link #byName} routes an incoming
 * webhook to the provider that sent it.
 */
@Service
public class PaymentGatewayRegistry {

    private final Map<GatewayName, PaymentGateway> gateways;
    private final SettingsService settings;

    public PaymentGatewayRegistry(List<PaymentGateway> gateways, SettingsService settings) {
        this.gateways = gateways.stream()
                .collect(Collectors.toMap(PaymentGateway::name, Function.identity()));
        this.settings = settings;
    }

    /** The provider an admin has selected and configured, for starting a new payment. */
    public PaymentGateway active() {
        String configured = settings.string(SettingKey.PAYMENTS_ACTIVE_GATEWAY);
        GatewayName name;
        try {
            name = GatewayName.valueOf(configured);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "No payment gateway is active");
        }
        PaymentGateway gateway = gateways.get(name);
        if (gateway == null || !gateway.isConfigured()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE,
                    "The active payment gateway (" + name + ") is not configured");
        }
        return gateway;
    }

    /** The provider a webhook claims to be from; 404 for an unknown path segment. */
    public PaymentGateway byName(GatewayName name) {
        PaymentGateway gateway = gateways.get(name);
        if (gateway == null) {
            throw new NotFoundException("Unknown payment gateway: " + name);
        }
        return gateway;
    }
}
