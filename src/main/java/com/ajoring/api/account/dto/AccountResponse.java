package com.ajoring.api.account.dto;

import com.ajoring.api.account.AccountStatus;
import com.ajoring.api.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountResponse(
        Long id,
        UUID publicId,
        String accountNo,
        AccountType type,
        String currency,
        BigDecimal balance,
        AccountStatus status,
        OffsetDateTime createdAt
) {
}
