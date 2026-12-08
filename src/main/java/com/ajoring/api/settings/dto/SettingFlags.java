package com.ajoring.api.settings.dto;

/**
 * The small, non-sensitive subset of settings the member apps need to shape
 * their UI (whether to show the Fund button, whether withdrawals go through an
 * approval queue). Safe for any authenticated user to read.
 */
public record SettingFlags(
        boolean fundingEnabled,
        String activeGateway,
        boolean withdrawalApprovalRequired
) {
}
