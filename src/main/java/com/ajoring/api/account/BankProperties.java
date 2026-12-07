package com.ajoring.api.account;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Institution settings, bound from {@code app.bank.*}. */
@ConfigurationProperties(prefix = "app.bank")
public record BankProperties(
        /** 3-digit institution code used to compute NUBAN check digits. */
        String institutionCode
) {
}
