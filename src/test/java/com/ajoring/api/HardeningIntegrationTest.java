package com.ajoring.api;

import com.ajoring.api.account.AccountType;
import com.ajoring.api.account.GlAccountRegistry;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.shared.config.CacheConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 7: hardening. Verifies the security response headers on API
 * responses, that page size is capped regardless of what the client asks for,
 * and that the Redis-backed cache abstraction actually caches GL-account ids.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HardeningIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired GlAccountRegistry glAccountRegistry;
    @Autowired CacheManager cacheManager;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @Test
    void api_responses_carry_the_security_headers() throws Exception {
        // Headers are written even on an unauthenticated 401.
        mockMvc.perform(get("/api/v1/members"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Permissions-Policy", containsString("geolocation=()")))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")));
    }

    @Test
    void page_size_is_capped_at_one_hundred() throws Exception {
        mockMvc.perform(get("/api/v1/members?page=0&size=500").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size", is(100)));
    }

    @Test
    void malformed_uuid_path_variable_is_a_bad_request_not_a_server_error() throws Exception {
        // A client that sends a non-UUID id (e.g. "undefined") must get a clean 400,
        // never a 500 that looks like an outage.
        mockMvc.perform(get("/api/v1/loans/undefined").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
    }

    @Test
    void gl_account_ids_are_cached_in_redis() throws Exception {
        Cache cache = cacheManager.getCache(CacheConfig.GL_ACCOUNT_IDS);
        assertThat(cache).isNotNull();
        cache.clear();

        Long first = glAccountRegistry.idOf(AccountType.GL_CASH);
        assertThat(first).isNotNull();

        // The lookup is now cached under the account type.
        Cache.ValueWrapper cached = cache.get(AccountType.GL_CASH);
        assertThat(cached).isNotNull();
        assertThat(cached.get()).isEqualTo(first);

        // A second call returns the same id (served from the cache).
        assertThat(glAccountRegistry.idOf(AccountType.GL_CASH)).isEqualTo(first);
    }

    private String adminToken() throws Exception {
        String email = "hardening-admin@ajoring.test";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"),
                    EnumSet.of(Role.ADMIN, Role.MEMBER)));
        }
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accessToken").asText();
    }
}
