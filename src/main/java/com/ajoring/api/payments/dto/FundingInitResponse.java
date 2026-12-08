package com.ajoring.api.payments.dto;

import com.ajoring.api.payments.GatewayName;

/**
 * What the client needs to send the member to checkout: our reference, the
 * gateway, and the hosted {@code authorizationUrl} to redirect/open.
 */
public record FundingInitResponse(
        String reference,
        GatewayName gateway,
        String authorizationUrl
) {
}
