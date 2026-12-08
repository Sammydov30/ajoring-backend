package com.ajoring.api.settings;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.EnumSet;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the admin-managed settings: admins can list and change them, changes
 * validate against the setting's type, a plain member cannot touch them, and the
 * public flags endpoint reflects updates.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SettingsIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired AppSettingRepository settings;
    @Autowired PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @Test
    void admin_can_list_settings_with_type_and_description() throws Exception {
        mockMvc.perform(get("/api/v1/settings").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key=='withdrawals.approval_required')].type", is(java.util.List.of("BOOLEAN"))));
    }

    @Test
    void admin_can_update_a_setting_and_flags_reflect_it() throws Exception {
        putSetting("payments.active_gateway", "FLUTTERWAVE", adminToken()).andExpect(status().isOk());
        putSetting("payments.funding_enabled", "true", adminToken()).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/settings/flags").header("Authorization", "Bearer " + memberToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fundingEnabled", is(true)))
                .andExpect(jsonPath("$.activeGateway", is("FLUTTERWAVE")));
    }

    @Test
    void an_invalid_value_is_rejected() throws Exception {
        putSetting("payments.funding_enabled", "maybe", adminToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));
        putSetting("payments.active_gateway", "STRIPE", adminToken())
                .andExpect(status().isBadRequest());
    }

    @Test
    void an_unknown_key_is_not_found() throws Exception {
        putSetting("does.not.exist", "x", adminToken()).andExpect(status().isNotFound());
    }

    @Test
    void a_member_cannot_read_or_change_settings() throws Exception {
        mockMvc.perform(get("/api/v1/settings").header("Authorization", "Bearer " + memberToken()))
                .andExpect(status().isForbidden());
        putSetting("payments.funding_enabled", "true", memberToken()).andExpect(status().isForbidden());
    }

    // --- helpers ---

    private org.springframework.test.web.servlet.ResultActions putSetting(String key, String value, String token)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/" + key)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"" + value + "\"}"));
    }

    private String adminToken() throws Exception {
        return tokenFor("settings-admin@ajoring.test", EnumSet.of(Role.ADMIN, Role.MEMBER));
    }

    private String memberToken() throws Exception {
        return tokenFor("settings-member@ajoring.test", EnumSet.of(Role.MEMBER));
    }

    private String tokenFor(String email, EnumSet<Role> roles) throws Exception {
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"), roles));
        }
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accessToken").asText();
    }
}
