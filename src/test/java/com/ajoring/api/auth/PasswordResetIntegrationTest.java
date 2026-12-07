package com.ajoring.api.auth;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.shared.event.PasswordResetRequestedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end password-reset flow against a real PostgreSQL (Testcontainers).
 * Notifications are disabled so no SMTP/SMS is attempted; the raw reset token is
 * captured through a synchronous after-commit test listener (the production
 * listener is async, so it cannot be observed deterministically).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, PasswordResetIntegrationTest.TokenCaptor.class})
class PasswordResetIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    TokenCaptor tokenCaptor;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @BeforeEach
    void clean() {
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        tokenCaptor.lastToken.set(null);
    }

    @Test
    void full_reset_flow_changes_the_password_and_token_is_single_use() throws Exception {
        register("reset@ajoring.test", "OldPassword1");

        // Request a reset: always 202, even though this address exists.
        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"reset@ajoring.test\"}"))
                .andExpect(status().isAccepted());

        String rawToken = tokenCaptor.lastToken.get();
        org.junit.jupiter.api.Assertions.assertNotNull(rawToken, "reset token should have been issued");

        // Confirm with the token and a new password.
        mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody(rawToken, "BrandNewPass1")))
                .andExpect(status().isNoContent());

        // The old password no longer works; the new one does.
        login("reset@ajoring.test", "OldPassword1", status().isUnauthorized());
        login("reset@ajoring.test", "BrandNewPass1", status().isOk());

        // The token is single-use: a second confirm is rejected.
        mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody(rawToken, "AnotherPass1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    void request_for_unknown_email_still_returns_202_and_issues_no_token() throws Exception {
        mockMvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@ajoring.test\"}"))
                .andExpect(status().isAccepted());

        org.junit.jupiter.api.Assertions.assertEquals(0, passwordResetTokenRepository.count());
    }

    @Test
    void confirm_with_a_bogus_token_is_rejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody("not-a-real-token", "WhateverPass1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    // --- helpers ---

    private void register(String email, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated());
    }

    private void login(String email, String password,
                       org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(expected);
    }

    private static String confirmBody(String token, String newPassword) {
        return "{\"token\":\"" + token + "\",\"newPassword\":\"" + newPassword + "\"}";
    }

    /** Captures the raw reset token synchronously, after the request transaction commits. */
    @TestConfiguration
    static class TokenCaptor {
        final AtomicReference<String> lastToken = new AtomicReference<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void onReset(PasswordResetRequestedEvent event) {
            lastToken.set(event.rawToken());
        }
    }
}
