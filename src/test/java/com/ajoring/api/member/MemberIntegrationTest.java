package com.ajoring.api.member;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.audit.AuditLogRepository;
import com.ajoring.api.auth.RefreshTokenRepository;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.EnumSet;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MemberIntegrationTest {

    @TempDir
    static Path kycDir;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("app.storage.kyc-dir", () -> kycDir.toString());
        // Rate limiting is not under test here; a running dev Redis would otherwise
        // accumulate login counts across tests and trip 429.
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        // KYC approval/rejection fires notification events; keep the test offline.
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired MemberRepository members;
    @Autowired KycDocumentRepository kycDocuments;
    @Autowired AuditLogRepository auditLogs;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void clean() {
        kycDocuments.deleteAll();
        members.deleteAll();
        refreshTokens.deleteAll();
        auditLogs.deleteAll();
        users.deleteAll();
    }

    @Test
    void member_creates_and_fetches_profile() throws Exception {
        String token = registerAndLogin("ada@ajoring.test");

        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Ada\",\"lastName\":\"Obi\",\"bvn\":\"12345678901\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberNo", notNullValue()))
                .andExpect(jsonPath("$.kycStatus", is("PENDING")))
                .andExpect(jsonPath("$.bvnMasked", is("*******8901")));

        mockMvc.perform(get("/api/v1/members/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName", is("Ada")));
    }

    @Test
    void duplicate_profile_is_409() throws Exception {
        String token = registerAndLogin("dup@ajoring.test");
        createProfile(token, "Dup", "User");

        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Dup\",\"lastName\":\"User\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void other_member_cannot_view_my_profile_by_id() throws Exception {
        String ownerToken = registerAndLogin("owner@ajoring.test");
        String memberId = createProfile(ownerToken, "Owner", "One");

        String otherToken = registerAndLogin("other@ajoring.test");
        mockMvc.perform(get("/api/v1/members/" + memberId).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    void admin_approves_kyc() throws Exception {
        String ownerToken = registerAndLogin("kyc@ajoring.test");
        String memberId = createProfile(ownerToken, "Kyc", "Candidate");

        String adminToken = createAdminAndLogin("admin@ajoring.test");
        mockMvc.perform(post("/api/v1/members/" + memberId + "/approval")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kycStatus", is("APPROVED")))
                .andExpect(jsonPath("$.reviewedBy", notNullValue()));
    }

    @Test
    void member_cannot_approve_kyc() throws Exception {
        String ownerToken = registerAndLogin("self@ajoring.test");
        String memberId = createProfile(ownerToken, "Self", "Approver");

        // same member (MEMBER role) attempts to approve -> role gate denies
        mockMvc.perform(post("/api/v1/members/" + memberId + "/approval")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void kyc_document_upload_and_list() throws Exception {
        String token = registerAndLogin("docs@ajoring.test");
        String memberId = createProfile(token, "Doc", "Holder");

        MockMultipartFile file = new MockMultipartFile(
                "file", "id.png", "image/png", new byte[]{1, 2, 3, 4});

        mockMvc.perform(multipart("/api/v1/members/" + memberId + "/kyc-documents")
                        .file(file)
                        .param("type", "NATIONAL_ID")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type", is("NATIONAL_ID")));

        mockMvc.perform(get("/api/v1/members/" + memberId + "/kyc-documents")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(1)));
    }

    // --- helpers ---

    private String registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isCreated());
        return login(email, "Password123");
    }

    private String createAdminAndLogin(String email) throws Exception {
        users.save(User.create(email, null, passwordEncoder.encode("Password123"), EnumSet.of(Role.ADMIN)));
        return login(email, "Password123");
    }

    private String login(String email, String password) throws Exception {
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accessToken").asText();
    }

    private String createProfile(String token, String first, String last) throws Exception {
        String json = mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(json);
        return node.get("publicId").asText();
    }
}
