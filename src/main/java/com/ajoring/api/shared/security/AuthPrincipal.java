package com.ajoring.api.shared.security;

import java.util.Set;

/**
 * The authenticated caller, derived from a validated JWT. Stored as the
 * {@code Authentication} principal and injectable with
 * {@code @AuthenticationPrincipal}.
 */
public record AuthPrincipal(Long userId, String email, Set<String> roles) {
}
