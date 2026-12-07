package com.ajoring.api.auth.dto;

/**
 * Tokens returned on login and refresh. {@code expiresIn} is the access token
 * lifetime in seconds. The refresh token is opaque and single-use (rotated).
 */
public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken
) {
    public static TokenResponse bearer(String accessToken, long expiresIn, String refreshToken) {
        return new TokenResponse(accessToken, "Bearer", expiresIn, refreshToken);
    }
}
