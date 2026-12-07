package com.ajoring.api.auth;

/**
 * System roles. Authority strings are {@code "ROLE_" + name()} (Spring Security
 * convention), so {@code @PreAuthorize("hasRole('ADMIN')")} works directly.
 */
public enum Role {
    MEMBER,
    TELLER,
    LOAN_OFFICER,
    ADMIN,
    AUDITOR;

    public String authority() {
        return "ROLE_" + name();
    }
}
