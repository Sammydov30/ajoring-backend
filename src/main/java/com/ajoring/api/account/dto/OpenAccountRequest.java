package com.ajoring.api.account.dto;

import com.ajoring.api.account.AccountType;
import jakarta.validation.constraints.NotNull;

/** Open a new account of the given type (a member may open SAVINGS or SHARES). */
public record OpenAccountRequest(
        @NotNull AccountType type
) {
}
