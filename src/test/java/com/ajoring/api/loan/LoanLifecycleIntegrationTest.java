package com.ajoring.api.loan;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.account.Account;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.account.AccountType;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.idempotency.IdempotencyRepository;
import com.ajoring.api.ledger.LedgerEntryRepository;
import com.ajoring.api.ledger.TransferRepository;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 5: the loan lifecycle. Verifies application, policy limits, the
 * maker-checker rule (an applicant may never approve or disburse their own loan),
 * disbursement into savings, the generated repayment schedule, interest-first
 * allocation, Idempotency-Key-safe disbursement, and - the headline - that every
 * loan movement keeps the double-entry ledger balanced and recognises interest
 * income correctly.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LoanLifecycleIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired TransferRepository transferRepository;
    @Autowired IdempotencyRepository idempotencyRepository;
    @Autowired LoanRepository loanRepository;
    @Autowired LoanInstallmentRepository loanInstallmentRepository;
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
        loanInstallmentRepository.deleteAll();
        loanRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll(accountRepository.findAll().stream()
                .filter(a -> a.getType().isMemberAccount()).toList());
    }

    @Test
    void full_lifecycle_apply_approve_disburse_and_repay_closes_the_loan_and_books_balance() throws Exception {
        String member = approvedMemberToken("borrower@ajoring.test");
        String savingsId = openSavings(member);
        BigDecimal interestIncomeBefore = glBalance(AccountType.GL_INTEREST_INCOME);

        // Apply for 120,000 over 12 months at the policy rate (12% flat → 14,400 interest).
        String loanId = applyLoan(member, "120000.00", 12);
        approve(adminToken(), loanId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")));

        disburse(adminToken(), loanId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DISBURSED")))
                .andExpect(jsonPath("$.totalInterest", is(14400.00)))
                .andExpect(jsonPath("$.outstandingPrincipal", is(120000.00)))
                .andExpect(jsonPath("$.outstandingInterest", is(14400.00)))
                .andExpect(jsonPath("$.schedule.length()", is(12)))
                .andExpect(jsonPath("$.schedule[0].principalDue", is(10000.00)))
                .andExpect(jsonPath("$.schedule[0].interestDue", is(1200.00)));

        // The member received the principal into savings.
        assertThat(balance(savingsId)).isEqualByComparingTo("120000.00");

        // Fund the interest (disbursement only covers principal), then repay in full.
        deposit(adminToken(), savingsId, "14400.00").andExpect(status().isOk());
        repay(member, loanId, "134400.00", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CLOSED")))
                .andExpect(jsonPath("$.outstandingPrincipal", is(0.00)))
                .andExpect(jsonPath("$.outstandingInterest", is(0.00)))
                .andExpect(jsonPath("$.schedule[11].status", is("PAID")));

        // Savings drained, loan account retired, interest income recognised, books balanced.
        assertThat(balance(savingsId)).isEqualByComparingTo("0.00");
        Long loanAccountId = loanRepository.findByPublicId(java.util.UUID.fromString(loanId))
                .orElseThrow().getAccountId();
        assertThat(accountRepository.findById(loanAccountId).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");
        assertThat(glBalance(AccountType.GL_INTEREST_INCOME).subtract(interestIncomeBefore))
                .isEqualByComparingTo("14400.00");
        assertLedgerBalanced();
    }

    @Test
    void partial_repayment_is_applied_interest_first_earliest_installment_first() throws Exception {
        String member = approvedMemberToken("partial@ajoring.test");
        String savingsId = openSavings(member);
        String loanId = applyLoan(member, "120000.00", 12);
        approve(adminToken(), loanId).andExpect(status().isOk());
        disburse(adminToken(), loanId, null).andExpect(status().isOk());

        // Pay exactly one installment (1,200 interest + 10,000 principal).
        repay(member, loanId, "11200.00", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DISBURSED")))
                .andExpect(jsonPath("$.outstandingInterest", is(13200.00)))
                .andExpect(jsonPath("$.outstandingPrincipal", is(110000.00)))
                .andExpect(jsonPath("$.schedule[0].status", is("PAID")))
                .andExpect(jsonPath("$.schedule[1].status", is("PENDING")));

        assertThat(balance(savingsId)).isEqualByComparingTo("108800.00"); // 120000 - 11200
        assertLedgerBalanced();
    }

    @Test
    void an_applicant_cannot_approve_their_own_loan() throws Exception {
        // A loan officer who is also a member applies for their own loan.
        String officer = staffMemberToken("officer@ajoring.test", Role.LOAN_OFFICER);
        String loanId = applyLoan(officer, "50000.00", 6);

        // Maker-checker: approving your own application is forbidden.
        approve(officer, loanId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        assertThat(loanRepository.findByPublicId(java.util.UUID.fromString(loanId)).orElseThrow().getStatus())
                .isEqualTo(LoanStatus.APPLIED);
    }

    @Test
    void a_loan_cannot_be_disbursed_before_it_is_approved() throws Exception {
        String member = approvedMemberToken("early@ajoring.test");
        openSavings(member);
        String loanId = applyLoan(member, "60000.00", 6);

        disburse(adminToken(), loanId, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CONFLICT")));
    }

    @Test
    void principal_below_the_policy_minimum_is_rejected() throws Exception {
        String member = approvedMemberToken("tiny@ajoring.test");
        mockMvc.perform(post("/api/v1/loans")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"principal\":1000.00,\"termMonths\":6}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("BUSINESS_RULE")));
    }

    @Test
    void disbursement_is_idempotent_when_retried_with_the_same_key() throws Exception {
        String member = approvedMemberToken("retry@ajoring.test");
        String savingsId = openSavings(member);
        String loanId = applyLoan(member, "100000.00", 10);
        approve(adminToken(), loanId).andExpect(status().isOk());

        String key = "disburse-key-001";
        String first = disburse(adminToken(), loanId, key)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long firstAccountId = objectMapper.readTree(first).get("accountId").asLong();

        // Retry with the same key: same loan account, money disbursed only once.
        String second = disburse(adminToken(), loanId, key)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(second).get("accountId").asLong()).isEqualTo(firstAccountId);

        assertThat(balance(savingsId)).isEqualByComparingTo("100000.00");
        assertThat(accountRepository.findAll().stream()
                .filter(a -> a.getType() == AccountType.LOAN).count()).isEqualTo(1);
        assertLedgerBalanced();
    }

    @Test
    void member_can_list_their_own_loans() throws Exception {
        String member = approvedMemberToken("listloans@ajoring.test");
        applyLoan(member, "60000.00", 6);

        mockMvc.perform(get("/api/v1/loans?page=0&size=50")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].status", is("APPLIED")));
    }

    @Test
    void a_member_cannot_view_another_members_loan() throws Exception {
        String alice = approvedMemberToken("alice-loan@ajoring.test");
        String loanId = applyLoan(alice, "80000.00", 8);

        String bob = approvedMemberToken("bob-loan@ajoring.test");
        mockMvc.perform(get("/api/v1/loans/" + loanId)
                        .header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());
    }

    // --- helpers ---

    private void assertLedgerBalanced() {
        assertThat(ledgerEntryRepository.debitMinusCredit()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private BigDecimal balance(String accountPublicId) {
        return accountRepository.findByPublicId(java.util.UUID.fromString(accountPublicId))
                .orElseThrow().getBalance();
    }

    private BigDecimal glBalance(AccountType type) {
        return accountRepository.findByType(type).orElseThrow().getBalance();
    }

    private String applyLoan(String token, String principal, int termMonths) throws Exception {
        String json = mockMvc.perform(post("/api/v1/loans")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"principal\":" + principal + ",\"termMonths\":" + termMonths + ",\"purpose\":\"Business\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("APPLIED")))
                .andExpect(jsonPath("$.loanNo", org.hamcrest.Matchers.startsWith("LN")))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private ResultActions approve(String token, String loanId) throws Exception {
        return mockMvc.perform(post("/api/v1/loans/" + loanId + "/approve")
                .header("Authorization", "Bearer " + token));
    }

    private ResultActions disburse(String token, String loanId, String idempotencyKey) throws Exception {
        var request = post("/api/v1/loans/" + loanId + "/disburse")
                .header("Authorization", "Bearer " + token);
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    private ResultActions repay(String token, String loanId, String amount, String idempotencyKey) throws Exception {
        var request = post("/api/v1/loans/" + loanId + "/repay")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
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

    /** Registers a member over HTTP, creates a profile, approves KYC, returns the token. */
    private String approvedMemberToken(String email) throws Exception {
        register(email);
        return approveProfile(email, login(email));
    }

    /** Creates a user with MEMBER + the given staff roles, then the member profile + KYC. */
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
        String email = "loan-admin@ajoring.test";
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
