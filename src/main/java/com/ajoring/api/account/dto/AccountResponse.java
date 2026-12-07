package com.ajoring.api.account.dto;

import com.ajoring.api.account.AccountStatus;
import com.ajoring.api.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record AccountResponse(
        Long id,
        String accountNo,
        AccountType type,
        String currency,
        BigDecimal balance,
        AccountStatus status,
        OffsetDateTime createdAt
) {
}
