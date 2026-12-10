package com.ajoring.api.payments;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Payment-gateway funding. Exercises the money-moving path end to end without
 * any network: a PENDING funding row is seeded, then the provider webhook is
 * delivered with a real HMAC signature. Verifies the signed webhook credits the
 * member's account through the ledger exactly once (idempotent on replay),
 * rejects a forged signature, refuses to credit on an amount mismatch, ignores
 * an unknown reference, and that funding is gated by the admin settings.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FundingIntegrationTest {

    private static final String PAYSTACK_SECRET = "sk_test_ajoring_webhook_secret";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired TransferRepository transferRepository;
    @Autowired FundingTransactionRepository fundingRepository;
    @Autowired AppSettingRepository appSettingRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
        registry.add("app.payments.paystack.secret-key", () -> PAYSTACK_SECRET);
        registry.add("app.payments.paystack.base-url", () -> "https://api.paystack.co");
    }

    @BeforeEach
    void clean() {
        fundingRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        appSettingRepository.deleteAll();
        accountRepository.deleteAll(accountRepository.findAll().stream()
                .filter(a -> a.getType().isMemberAccount()).toList());
    }

    @Test
    void a_signed_paystack_webhook_credits_the_account_through_the_ledger() throws Exception {
        long accountId = seedPendingFunding("fund-ok@ajoring.test", "5000.00");

        String body = paystackBody("charge.success", referenceOf(accountId), "success", 500000);
        deliverPaystack(body).andExpect(status().isOk());

        assertThat(balance(accountId)).isEqualByComparingTo("5000.00");
        assertThat(fundingRepository.findAll().get(0).getStatus()).isEqualTo(FundingStatus.SUCCESS);
        assertLedgerBalanced();
    }

    @Test
    void a_replayed_webhook_credits_only_once() throws Exception {
        long accountId = seedPendingFunding("fund-replay@ajoring.test", "5000.00");
        String body = paystackBody("charge.success", referenceOf(accountId), "success", 500000);

        deliverPaystack(body).andExpect(status().isOk());
        deliverPaystack(body).andExpect(status().isOk()); // replay

        assertThat(balance(accountId)).isEqualByComparingTo("5000.00");
        assertLedgerBalanced();
    }

    @Test
    void a_forged_signature_is_rejected_and_nothing_is_credited() throws Exception {
        long accountId = seedPendingFunding("fund-forged@ajoring.test", "5000.00");
        String body = paystackBody("charge.success", referenceOf(accountId), "success", 500000);

        mockMvc.perform(post("/api/v1/payments/webhook/PAYSTACK")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", "deadbeef")
                        .content(body))
                .andExpect(status().isForbidden());

        assertThat(balance(accountId)).isEqualByComparingTo("0.00");
        assertThat(fundingRepository.findAll().get(0).getStatus()).isEqualTo(FundingStatus.PENDING);
    }

    @Test
    void an_amount_mismatch_does_not_credit() throws Exception {
        long accountId = seedPendingFunding("fund-mismatch@ajoring.test", "5000.00");
        // Webhook claims 1,000 (100000 kobo) but we initialized 5,000.
        String body = paystackBody("charge.success", referenceOf(accountId), "success", 100000);
        deliverPaystack(body).andExpect(status().isOk());

        assertThat(balance(accountId)).isEqualByComparingTo("0.00");
        assertThat(fundingRepository.findAll().get(0).getStatus()).isEqualTo(FundingStatus.PENDING);
    }

    @Test
    void an_unknown_reference_is_acknowledged_without_effect() throws Exception {
        String body = paystackBody("charge.success", "FND-does-not-exist", "success", 500000);
        deliverPaystack(body).andExpect(status().isOk());
        assertThat(fundingRepository.count()).isZero();
    }

    @Test
    void funding_is_refused_when_disabled_by_settings() throws Exception {
        String member = approvedMemberToken("fund-disabled@ajoring.test");
        long accountId = openSavings(member);
        // Default settings: payments.funding_enabled = false.
        mockMvc.perform(post("/api/v1/payments/fund")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountPublicId\":\"" + publicIdOf(accountId) + "\",\"amount\":5000.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("BUSINESS_RULE")));
    }

    @Test
    void funding_is_refused_when_the_active_gateway_is_not_configured() throws Exception {
        setSetting("payments.funding_enabled", "true");
        setSetting("payments.active_gateway", "MONNIFY"); // not configured in this test

        String member = approvedMemberToken("fund-noconfig@ajoring.test");
        long accountId = openSavings(member);
        mockMvc.perform(post("/api/v1/payments/fund")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountPublicId\":\"" + publicIdOf(accountId) + "\",\"amount\":5000.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("BUSINESS_RULE")));
    }

    // --- helpers ---

    /** Opens a savings account for a fresh member and seeds a PENDING Paystack funding of {@code amount}. */
    private long seedPendingFunding(String email, String amount) throws Exception {
        String member = approvedMemberToken(email);
        long accountId = openSavings(member);
        long memberId = accountRepository.findById(accountId).orElseThrow().getMemberId();
        long userId = userRepository.findByEmail(email).orElseThrow().getId();
        fundingRepository.save(FundingTransaction.initiate(
                "FND-" + accountId, GatewayName.PAYSTACK, memberId, accountId, new BigDecimal(amount), userId));
        return accountId;
    }

    private String referenceOf(long accountId) {
        return "FND-" + accountId;
    }

    private org.springframework.test.web.servlet.ResultActions deliverPaystack(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/payments/webhook/PAYSTACK")
                .contentType(MediaType.APPLICATION_JSON)
                .header("x-paystack-signature", hmacSha512(PAYSTACK_SECRET, body))
                .content(body));
    }

    private static String paystackBody(String event, String reference, String statusValue, long amountKobo) {
        return "{\"event\":\"" + event + "\",\"data\":{\"reference\":\"" + reference
                + "\",\"status\":\"" + statusValue + "\",\"amount\":" + amountKobo + "}}";
    }

    private static String hmacSha512(String secret, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private void assertLedgerBalanced() {
        assertThat(ledgerEntryRepository.debitMinusCredit()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private BigDecimal balance(long accountId) {
        return accountRepository.findById(accountId).orElseThrow().getBalance();
    }

    private String publicIdOf(long accountId) {
        return accountRepository.findById(accountId).orElseThrow().getPublicId().toString();
    }

    private void setSetting(String key, String value) throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/settings/" + key)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + value + "\"}"))
                .andExpect(status().isOk());
    }

    private long openSavings(String token) throws Exception {
        String json = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("id").asLong();
    }

    private String approvedMemberToken(String email) throws Exception {
        register(email);
        String token = login(email);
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
        String email = "fund-admin@ajoring.test";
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
