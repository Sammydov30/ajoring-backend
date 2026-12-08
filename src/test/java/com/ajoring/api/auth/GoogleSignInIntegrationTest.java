package com.ajoring.api.auth;

import com.ajoring.api.TestcontainersConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Google sign-in, verified end-to-end with no external network: a local HTTP
 * stub serves a JWKS for an RSA keypair generated here, and tokens are signed
 * with the matching private key. Covers first-time sign-up, returning sign-in,
 * a wrong audience, an unverified email and a missing credential.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GoogleSignInIntegrationTest {

    private static final String CLIENT_ID = "ajoring-test-client.apps.googleusercontent.com";
    private static final String KID = "test-key-1";
    private static final String ISSUER = "https://accounts.google.com";

    private static final KeyPair KEY_PAIR;
    private static final HttpServer STUB;
    private static final String CERTS_URL;

    static {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KEY_PAIR = gen.generateKeyPair();

            byte[] jwks = jwks((RSAPublicKey) KEY_PAIR.getPublic()).getBytes(StandardCharsets.UTF_8);
            STUB = HttpServer.create(new InetSocketAddress(0), 0);
            STUB.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwks.length);
                try (var os = exchange.getResponseBody()) {
                    os.write(jwks);
                }
            });
            STUB.start();
            CERTS_URL = "http://localhost:" + STUB.getAddress().getPort() + "/certs";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.auth.google.client-id", () -> CLIENT_ID);
        registry.add("app.auth.google.certs-url", () -> CERTS_URL);
    }

    @AfterAll
    static void stopStub() {
        STUB.stop(0);
    }

    @Test
    void a_first_google_sign_in_creates_the_account_and_returns_tokens() throws Exception {
        String email = "google-new@ajoring.test";
        String token = idToken(email, true, CLIENT_ID);

        String body = mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(objectMapper.readTree(body).get("accessToken").asText())
                .isNotBlank();
        org.assertj.core.api.Assertions.assertThat(userRepository.findByEmail(email)).isPresent();
    }

    @Test
    void a_returning_google_sign_in_reuses_the_existing_account() throws Exception {
        String email = "google-returning@ajoring.test";
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + idToken(email, true, CLIENT_ID) + "\"}"))
                .andExpect(status().isOk());
        long id = userRepository.findByEmail(email).orElseThrow().getId();

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + idToken(email, true, CLIENT_ID) + "\"}"))
                .andExpect(status().isOk());

        org.assertj.core.api.Assertions.assertThat(userRepository.findByEmail(email).orElseThrow().getId())
                .isEqualTo(id);
    }

    @Test
    void a_token_for_a_different_audience_is_rejected() throws Exception {
        String token = idToken("google-wrongaud@ajoring.test", true, "some-other-client");
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + token + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void an_unverified_google_email_is_rejected() throws Exception {
        String token = idToken("google-unverified@ajoring.test", false, CLIENT_ID);
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + token + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void a_missing_credential_is_a_validation_error() throws Exception {
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- helpers ---

    private static String idToken(String email, boolean emailVerified, String audience) {
        return Jwts.builder()
                .header().keyId(KID).and()
                .issuer(ISSUER)
                .audience().add(audience).and()
                .subject("google-sub-" + email)
                .claim("email", email)
                .claim("email_verified", emailVerified)
                .claim("name", "Test Google User")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 600_000))
                .signWith((PrivateKey) KEY_PAIR.getPrivate(), Jwts.SIG.RS256)
                .compact();
    }

    private static String jwks(RSAPublicKey key) {
        String n = base64Url(key.getModulus());
        String e = base64Url(key.getPublicExponent());
        return "{\"keys\":[{\"kty\":\"RSA\",\"alg\":\"RS256\",\"use\":\"sig\",\"kid\":\"" + KID
                + "\",\"n\":\"" + n + "\",\"e\":\"" + e + "\"}]}";
    }

    private static String base64Url(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            bytes = trimmed;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
