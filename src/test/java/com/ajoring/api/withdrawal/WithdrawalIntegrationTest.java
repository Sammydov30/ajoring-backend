package com.ajoring.api.withdrawal;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.idempotency.IdempotencyRepository;
import com.ajoring.api.ledger.LedgerEntryRepository;
import com.ajoring.api.ledger.TransferRepository;
import com.ajoring.api.settings.AppSettingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The member withdrawal workflow driven by the admin settings: the queued
 * approval path (default), straight-through when approval is disabled, the
 * auto-approve limit, the available-balance guard (including funds already
 * spoken for by other pending requests), the maker-checker rule, reject/cancel,
 * and the headline safety property - approving a request whose funds have since
 * been drained fails with INSUFFICIENT_FUNDS and leaves the request PENDING.
 * Every settlement keeps the double-entry ledger balanced.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WithdrawalIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired TransferRepository transferRepository;
    @Autowired IdempotencyRepository idempotencyRepository;
    @Autowired WithdrawalRequestRepository withdrawalRepository;
    @Autowired AppSettingRepository appSettingRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @BeforeEach
    void clean() {
        idempotencyRepository.deleteAll();
        withdrawalRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        // Reset settings to their SettingKey defaults (approval required, no auto-approve).
        appSettingRepository.deleteAll();
        accountRepository.deleteAll(accountRepository.findAll().stream()
                .filter(a -> a.getType().isMemberAccount()).toList());
    }

    @Test
    void approval_required_queues_the_request_then_admin_approval_settles_it() throws Exception {
        String member = approvedMemberToken("wd-queue@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());

        long id = requestWithdrawal(member, savingsId, "2000.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.autoApproved", is(false)))
                .andExpect(jsonPath("$.requestNo", org.hamcrest.Matchers.startsWith("WR")))
                .andReturn().getResponse().getContentAsString().transform(this::idOf);

        // Nothing has moved while the request is pending.
        assertThat(balance(savingsId)).isEqualByComparingTo("5000.00");

        approve(adminToken(), id, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.transferReference", org.hamcrest.Matchers.startsWith("WDR")));

        assertThat(balance(savingsId)).isEqualByComparingTo("3000.00");
        assertLedgerBalanced();
    }

    @Test
    void straight_through_settles_immediately_when_approval_is_disabled() throws Exception {
        setSetting("withdrawals.approval_required", "false");

        String member = approvedMemberToken("wd-straight@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());

        requestWithdrawal(member, savingsId, "2000.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.autoApproved", is(true)))
                .andExpect(jsonPath("$.transferReference", org.hamcrest.Matchers.startsWith("WDR")));

        assertThat(balance(savingsId)).isEqualByComparingTo("3000.00");
        assertLedgerBalanced();
    }

    @Test
    void auto_approve_limit_settles_small_requests_but_queues_larger_ones() throws Exception {
        setSetting("withdrawals.auto_approve_limit", "1000");

        String member = approvedMemberToken("wd-auto@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());

        // At or under the limit: settles automatically.
        requestWithdrawal(member, savingsId, "1000.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.autoApproved", is(true)));
        assertThat(balance(savingsId)).isEqualByComparingTo("4000.00");

        // Over the limit: queued for staff.
        requestWithdrawal(member, savingsId, "2000.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")));
        assertThat(balance(savingsId)).isEqualByComparingTo("4000.00");
        assertLedgerBalanced();
    }

    @Test
    void a_request_cannot_exceed_the_available_balance_net_of_other_pending_requests() throws Exception {
        String member = approvedMemberToken("wd-available@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "1000.00").andExpect(status().isOk());

        // More than the whole balance: rejected outright.
        requestWithdrawal(member, savingsId, "2000.00", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("BUSINESS_RULE")));

        // A first pending request reserves 600 of the 1000 available.
        requestWithdrawal(member, savingsId, "600.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")));

        // A second request for 600 would exceed the remaining 400 available.
        requestWithdrawal(member, savingsId, "600.00", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("BUSINESS_RULE")));
    }

    @Test
    void staff_can_reject_a_pending_request_with_a_reason() throws Exception {
        String member = approvedMemberToken("wd-reject@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());

        long id = idOf(requestWithdrawal(member, savingsId, "2000.00", null)
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/api/v1/withdrawals/" + id + "/reject")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspected duplicate\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REJECTED")))
                .andExpect(jsonPath("$.rejectionReason", is("Suspected duplicate")));

        assertThat(balance(savingsId)).isEqualByComparingTo("5000.00");
    }

    @Test
    void member_can_cancel_their_own_pending_request_but_not_anothers() throws Exception {
        String alice = approvedMemberToken("wd-alice@ajoring.test");
        String savingsId = openSavings(alice);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());
        long id = idOf(requestWithdrawal(alice, savingsId, "2000.00", null)
                .andReturn().getResponse().getContentAsString());

        String bob = approvedMemberToken("wd-bob@ajoring.test");
        mockMvc.perform(post("/api/v1/withdrawals/" + id + "/cancel")
                        .header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/withdrawals/" + id + "/cancel")
                        .header("Authorization", "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CANCELLED")));
    }

    @Test
    void a_member_who_is_staff_cannot_approve_their_own_request() throws Exception {
        String adminMember = staffMemberToken("wd-self@ajoring.test", Role.ADMIN);
        String savingsId = openSavings(adminMember);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());
        long id = idOf(requestWithdrawal(adminMember, savingsId, "2000.00", null)
                .andReturn().getResponse().getContentAsString());

        approve(adminMember, id, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        assertThat(withdrawalRepository.findById(id).orElseThrow().getStatus())
                .isEqualTo(WithdrawalStatus.PENDING);
    }

    @Test
    void approving_a_request_whose_funds_were_drained_fails_and_leaves_it_pending() throws Exception {
        String member = approvedMemberToken("wd-drained@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "1000.00").andExpect(status().isOk());

        long id = idOf(requestWithdrawal(member, savingsId, "1000.00", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andReturn().getResponse().getContentAsString());

        // Drain the account over the counter (bypasses the pending reservation).
        mockMvc.perform(post("/api/v1/accounts/" + savingsId + "/withdrawal")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000.00}"))
                .andExpect(status().isOk());
        assertThat(balance(savingsId)).isEqualByComparingTo("0.00");

        // The funds are gone: approval now fails and the request is untouched.
        approve(adminToken(), id, null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INSUFFICIENT_FUNDS")));

        assertThat(withdrawalRepository.findById(id).orElseThrow().getStatus())
                .isEqualTo(WithdrawalStatus.PENDING);
        assertLedgerBalanced();
    }

    @Test
    void member_lists_their_own_requests_and_cannot_see_the_staff_queue() throws Exception {
        String member = approvedMemberToken("wd-list@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "5000.00").andExpect(status().isOk());
        requestWithdrawal(member, savingsId, "2000.00", null).andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/withdrawals?page=0&size=50")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].status", is("PENDING")));

        // The staff queue is staff-only.
        mockMvc.perform(get("/api/v1/withdrawals/all")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/withdrawals/all?status=PENDING")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));
    }

    // --- helpers ---

    private void assertLedgerBalanced() {
        assertThat(ledgerEntryRepository.debitMinusCredit()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private BigDecimal balance(String accountPublicId) {
        return accountRepository.findByPublicId(java.util.UUID.fromString(accountPublicId)).orElseThrow().getBalance();
    }

    private long idOf(String json) {
        try {
            return objectMapper.readTree(json).get("id").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions requestWithdrawal(String token, String accountPublicId, String amount, String key) throws Exception {
        var request = post("/api/v1/withdrawals")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountPublicId\":\"" + accountPublicId + "\",\"amount\":" + amount + "}");
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private ResultActions approve(String token, long id, String key) throws Exception {
        var request = post("/api/v1/withdrawals/" + id + "/approve")
                .header("Authorization", "Bearer " + token);
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private void setSetting(String key, String value) throws Exception {
        mockMvc.perform(put("/api/v1/settings/" + key)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + value + "\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions deposit(String token, String accountId, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/accounts/" + accountId + "/deposit")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private String openSavings(String token) throws Exception {
        String json = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private String approvedMemberToken(String email) throws Exception {
        register(email);
        return approveProfile(email, login(email));
    }

    private String staffMemberToken(String email, Role... extra) throws Exception {
        EnumSet<Role> roles = EnumSet.of(Role.MEMBER);
        roles.addAll(EnumSet.copyOf(java.util.List.of(extra)));
        userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"), roles));
        return approveProfile(email, login(email));
    }

    private String approveProfile(String email, String token) throws Exception {
        String profile = mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Test\",\"lastName\":\"User\",\"dateOfBirth\":\"1990-01-01\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String memberId = objectMapper.readTree(profile).get("publicId").asText();
        mockMvc.perform(post("/api/v1/members/" + memberId + "/approval")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk());
        return token;
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isCreated());
    }

    private String login(String email) throws Exception {
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accessToken").asText();
    }

    private String adminCache;

    private String adminToken() throws Exception {
        if (adminCache != null) return adminCache;
        String email = "wd-admin@ajoring.test";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"),
                    EnumSet.of(Role.ADMIN, Role.MEMBER)));
        }
        adminCache = login(email);
        return adminCache;
    }

    private static org.hamcrest.Matcher<Object> is(Object v) {
        return org.hamcrest.Matchers.is(v);
    }
}
