package com.ajoring.api.payments.dto;

import com.ajoring.api.payments.FundingStatus;
import com.ajoring.api.payments.GatewayName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** A funding attempt as shown to the member. */
public record FundingResponse(
        Long id,
        String reference,
        GatewayName gateway,
        Long accountId,
        BigDecimal amount,
        FundingStatus status,
        String transferReference,
        OffsetDateTime paidAt,
        OffsetDateTime createdAt
) {
}
