package com.ajoring.api.auth;

import com.ajoring.api.auth.dto.ChangePasswordRequest;
import com.ajoring.api.auth.dto.GoogleConfigResponse;
import com.ajoring.api.auth.dto.GoogleSignInRequest;
import com.ajoring.api.auth.dto.LoginRequest;
import com.ajoring.api.auth.dto.PasswordResetConfirmRequest;
import com.ajoring.api.auth.dto.PasswordResetRequest;
import com.ajoring.api.auth.dto.RefreshRequest;
import com.ajoring.api.auth.dto.RegisterRequest;
import com.ajoring.api.auth.dto.TokenResponse;
import com.ajoring.api.auth.dto.UserResponse;
import com.ajoring.api.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints. HTTP concerns only: validation, status codes and
 * reading the current user. All logic is in {@link AuthService}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;
    private final GoogleProperties googleProperties;

    public AuthController(AuthService authService, GoogleProperties googleProperties) {
        this.authService = authService;
        this.googleProperties = googleProperties;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new member account")
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Log in and receive access + refresh tokens")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, clientIp(http));
    }

    @PostMapping("/google")
    @Operation(summary = "Sign in (or sign up) with a Google ID token; returns access + refresh tokens")
    public TokenResponse googleSignIn(@Valid @RequestBody GoogleSignInRequest request) {
        return authService.googleSignIn(request.idToken());
    }

    @GetMapping("/google/config")
    @Operation(summary = "Whether Google sign-in is enabled, and the public client id for the button")
    public GoogleConfigResponse googleConfig() {
        boolean enabled = googleProperties.configured();
        return new GoogleConfigResponse(enabled, enabled ? googleProperties.clientId() : null);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for a new token pair (rotates the refresh token)")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Revoke a refresh token")
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }

    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Request a password-reset link (always returns 202, even for unknown emails)")
    public void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        authService.requestPasswordReset(request.email());
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Set a new password using a reset token (revokes all sessions)")
    public void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        authService.confirmPasswordReset(request.token(), request.newPassword());
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Get the current authenticated user")
    public UserResponse me(@AuthenticationPrincipal AuthPrincipal principal) {
        return authService.me(principal.userId());
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Change the current user's password (revokes other sessions)")
    public void changePassword(@AuthenticationPrincipal AuthPrincipal principal,
                               @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(principal.userId(), request);
    }

    /** First hop from X-Forwarded-For (set by the reverse proxy), else the socket address. */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
