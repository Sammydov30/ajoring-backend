package com.ajoring.api.account;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.idempotency.IdempotencyRepository;
import com.ajoring.api.ledger.LedgerEntryRepository;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.ledger.TransferRepository;
import com.ajoring.api.ledger.TransferType;
import com.ajoring.api.loan.LoanInstallmentRepository;
import com.ajoring.api.loan.LoanRepository;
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

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The money core (milestones 3-4). Verifies account opening, deposit/withdrawal,
 * the statement, authorization, member-to-member transfers, Idempotency-Key
 * replay/conflict, and (the headline) that the double-entry ledger keeps
 * SUM(debits) = SUM(credits) and conserves money even under concurrency.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountLedgerIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired TransferRepository transferRepository;
    @Autowired IdempotencyRepository idempotencyRepository;
    @Autowired LoanRepository loanRepository;
    @Autowired LoanInstallmentRepository loanInstallmentRepository;
    @Autowired LedgerService ledgerService;
    @Autowired NubanGenerator nubanGenerator;
    @Autowired PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
    }

    @BeforeEach
    void clean() {
        // Keep the seeded GL accounts; remove everything created by prior tests,
        // in FK order: idempotency keys, loan schedule + loans (they reference
        // accounts), ledger entries, transfers, then member accounts.
        idempotencyRepository.deleteAll();
        loanInstallmentRepository.deleteAll();
        loanRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll(accountRepository.findAll().stream()
                .filter(a -> a.getType().isMemberAccount()).toList());
    }

    @Test
    void member_opens_account_teller_deposits_and_statement_reflects_it() throws Exception {
        String memberToken = approvedMemberToken("saver@ajoring.test");
        String accountId = openAccount(memberToken, "SAVINGS");
        String adminToken = adminToken();

        // Teller/admin deposits 5,000.00 and then withdraws 1,200.50.
        deposit(adminToken, accountId, "5000.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference", org.hamcrest.Matchers.startsWith("DEP-")));
        withdraw(adminToken, accountId, "1200.50")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference", org.hamcrest.Matchers.startsWith("WDR-")));

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(accountId)).orElseThrow().getBalance())
                .isEqualByComparingTo("3799.50");

        // The owner sees two statement lines, newest first.
        mockMvc.perform(get("/api/v1/accounts/" + accountId + "/statement")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[0].type", is("WITHDRAWAL")))
                .andExpect(jsonPath("$.content[0].direction", is("DEBIT")))
                .andExpect(jsonPath("$.content[1].type", is("DEPOSIT")));

        assertLedgerBalanced();
    }

    @Test
    void withdrawal_beyond_balance_is_rejected_and_changes_nothing() throws Exception {
        String memberToken = approvedMemberToken("broke@ajoring.test");
        String accountId = openAccount(memberToken, "SAVINGS");
        String adminToken = adminToken();
        deposit(adminToken, accountId, "100.00").andExpect(status().isOk());

        withdraw(adminToken, accountId, "500.00")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INSUFFICIENT_FUNDS")));

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(accountId)).orElseThrow().getBalance())
                .isEqualByComparingTo("100.00");
        assertLedgerBalanced();
    }

    @Test
    void member_cannot_deposit_and_cannot_see_another_members_account() throws Exception {
        String aliceToken = approvedMemberToken("alice@ajoring.test");
        String aliceAccount = openAccount(aliceToken, "SAVINGS");
        String bobToken = approvedMemberToken("bob@ajoring.test");

        // A member may not call the teller deposit endpoint.
        deposit(aliceToken, aliceAccount, "100.00").andExpect(status().isForbidden());

        // Bob may not read Alice's account.
        mockMvc.perform(get("/api/v1/accounts/" + aliceAccount)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void ledger_conserves_money_and_stays_balanced_under_concurrency() throws Exception {
        // Five member accounts seeded with 1,000.00 each (deposited from GL_CASH).
        int n = 5;
        long[] ids = new long[n];
        Long cashId = accountRepository.findByType(AccountType.GL_CASH).orElseThrow().getId();
        for (int i = 0; i < n; i++) {
            Account acc = accountRepository.save(
                    Account.openForMember(nubanGenerator.forSerial(accountRepository.nextAccountSerial()), null, AccountType.SAVINGS));
            ids[i] = acc.getId();
            ledgerService.post(new LedgerService.Posting(cashId, acc.getId(), new BigDecimal("1000.00"),
                    TransferType.DEPOSIT, "seed", null));
        }
        BigDecimal totalBefore = sumBalances(ids);

        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger done = new AtomicInteger();
        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    for (int k = 0; k < 10; k++) {
                        int a = ThreadLocalRandom.current().nextInt(n);
                        int b = ThreadLocalRandom.current().nextInt(n);
                        if (a == b) continue;
                        BigDecimal amt = new BigDecimal(ThreadLocalRandom.current().nextInt(1, 50) + ".00");
                        try {
                            ledgerService.post(new LedgerService.Posting(ids[a], ids[b], amt,
                                    TransferType.TRANSFER, "shuffle", null));
                        } catch (RuntimeException ignored) {
                            // insufficient funds / lock contention rolls back cleanly
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.incrementAndGet();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        assertThat(done.get()).isEqualTo(threads);

        // Money is conserved among the member accounts, none went negative,
        // and the global ledger remains perfectly balanced.
        assertThat(sumBalances(ids)).isEqualByComparingTo(totalBefore);
        for (long id : ids) {
            assertThat(accountRepository.findById(id).orElseThrow().getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        }
        assertLedgerBalanced();
    }

    @Test
    void member_transfers_to_another_member_updates_both_balances() throws Exception {
        String alice = approvedMemberToken("alice-xfer@ajoring.test");
        String aliceId = openAccount(alice, "SAVINGS");
        deposit(adminToken(), aliceId, "1000.00").andExpect(status().isOk());

        String bob = approvedMemberToken("bob-xfer@ajoring.test");
        String bobId = openAccount(bob, "SAVINGS");
        String bobNo = accountNoOf(bobId, bob);

        transfer(alice, aliceId, bobNo, "300.00", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type", is("TRANSFER")))
                .andExpect(jsonPath("$.reference", org.hamcrest.Matchers.startsWith("TRF-")));

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(aliceId)).orElseThrow().getBalance()).isEqualByComparingTo("700.00");
        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(bobId)).orElseThrow().getBalance()).isEqualByComparingTo("300.00");
        assertLedgerBalanced();
    }

    @Test
    void transfer_with_idempotency_key_is_safe_to_retry() throws Exception {
        String alice = approvedMemberToken("alice-idem@ajoring.test");
        String aliceId = openAccount(alice, "SAVINGS");
        deposit(adminToken(), aliceId, "1000.00").andExpect(status().isOk());

        String bob = approvedMemberToken("bob-idem@ajoring.test");
        String bobId = openAccount(bob, "SAVINGS");
        String bobNo = accountNoOf(bobId, bob);

        String key = "transfer-key-001";
        String first = transfer(alice, aliceId, bobNo, "200.00", key)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String firstRef = objectMapper.readTree(first).get("reference").asText();

        // Retry with the same key and body: same response, money moved only once.
        String second = transfer(alice, aliceId, bobNo, "200.00", key)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(second).get("reference").asText()).isEqualTo(firstRef);

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(aliceId)).orElseThrow().getBalance()).isEqualByComparingTo("800.00");
        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(bobId)).orElseThrow().getBalance()).isEqualByComparingTo("200.00");
        assertThat(transferRepository.count()).isEqualTo(2); // 1 seed deposit + 1 transfer, not 2 transfers
        assertLedgerBalanced();
    }

    @Test
    void idempotency_key_reuse_with_a_different_body_is_a_conflict() throws Exception {
        String alice = approvedMemberToken("alice-conf@ajoring.test");
        String aliceId = openAccount(alice, "SAVINGS");
        deposit(adminToken(), aliceId, "1000.00").andExpect(status().isOk());

        String bob = approvedMemberToken("bob-conf@ajoring.test");
        String bobId = openAccount(bob, "SAVINGS");
        String bobNo = accountNoOf(bobId, bob);

        String key = "transfer-key-002";
        transfer(alice, aliceId, bobNo, "200.00", key).andExpect(status().isOk());

        // Same key, different amount: rejected, and nothing extra is moved.
        transfer(alice, aliceId, bobNo, "300.00", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("CONFLICT")));

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(aliceId)).orElseThrow().getBalance()).isEqualByComparingTo("800.00");
        assertLedgerBalanced();
    }

    @Test
    void member_cannot_transfer_from_another_members_account() throws Exception {
        String alice = approvedMemberToken("alice-auth@ajoring.test");
        String aliceId = openAccount(alice, "SAVINGS");
        deposit(adminToken(), aliceId, "1000.00").andExpect(status().isOk());

        String bob = approvedMemberToken("bob-auth@ajoring.test");
        String bobId = openAccount(bob, "SAVINGS");
        String bobNo = accountNoOf(bobId, bob);

        // Bob tries to move money OUT of Alice's account.
        transfer(bob, aliceId, bobNo, "100.00", null)
                .andExpect(status().isForbidden());

        assertThat(accountRepository.findByPublicId(java.util.UUID.fromString(aliceId)).orElseThrow().getBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    void unknown_endpoint_is_404_not_500() throws Exception {
        mockMvc.perform(get("/api/v1/does-not-exist")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
    }

    @Test
    void member_can_list_their_own_accounts() throws Exception {
        String member = approvedMemberToken("listacct@ajoring.test");
        openAccount(member, "SAVINGS");
        openAccount(member, "SHARES");

        mockMvc.perform(get("/api/v1/accounts")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));
    }

    @Test
    void staff_can_list_a_members_accounts_but_a_member_cannot() throws Exception {
        String member = approvedMemberToken("multi@ajoring.test");
        openAccount(member, "SAVINGS");
        openAccount(member, "SHARES");
        String memberId = memberIdOf(member);

        mockMvc.perform(get("/api/v1/accounts/member/" + memberId)
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));

        // A non-staff member may not list another member's accounts.
        String nosy = approvedMemberToken("nosy@ajoring.test");
        mockMvc.perform(get("/api/v1/accounts/member/" + memberId)
                        .header("Authorization", "Bearer " + nosy))
                .andExpect(status().isForbidden());
    }

    @Test
    void member_sees_their_transactions_across_accounts_newest_first() throws Exception {
        String member = approvedMemberToken("txns@ajoring.test");
        String savings = openAccount(member, "SAVINGS");
        deposit(adminToken(), savings, "20000.00").andExpect(status().isOk());
        deposit(adminToken(), savings, "5000.00").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/accounts/transactions?page=0&size=20")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content[0].amount", is(5000.00)))
                .andExpect(jsonPath("$.content[0].accountType", is("SAVINGS")))
                .andExpect(jsonPath("$.content[0].direction", is("CREDIT")));
    }

    // --- helpers ---

    private String memberIdOf(String token) throws Exception {
        String json = mockMvc.perform(get("/api/v1/members/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private void assertLedgerBalanced() {
        assertThat(ledgerEntryRepository.debitMinusCredit()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private BigDecimal sumBalances(long[] ids) {
        BigDecimal sum = BigDecimal.ZERO;
        for (long id : ids) {
            sum = sum.add(accountRepository.findById(id).orElseThrow().getBalance());
        }
        return sum;
    }

    /** Registers a member, logs in, creates a profile, approves KYC (as admin), returns the member token. */
    private String approvedMemberToken(String email) throws Exception {
        register(email);
        String token = login(email);
        String profile = mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Test\",\"lastName\":\"User\",\"dateOfBirth\":\"1995-04-23\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String memberId = objectMapper.readTree(profile).get("publicId").asText();

        mockMvc.perform(post("/api/v1/members/" + memberId + "/approval")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk());
        return token;
    }

    private String openAccount(String token, String type) throws Exception {
        String json = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"" + type + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountNo", org.hamcrest.Matchers.hasLength(10)))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private org.springframework.test.web.servlet.ResultActions deposit(String token, String id, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/accounts/" + id + "/deposit")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private org.springframework.test.web.servlet.ResultActions withdraw(String token, String id, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/accounts/" + id + "/withdrawal")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private String accountNoOf(String id, String token) throws Exception {
        String json = mockMvc.perform(get("/api/v1/accounts/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accountNo").asText();
    }

    private org.springframework.test.web.servlet.ResultActions transfer(
            String token, String fromId, String toAccountNo, String amount, String idempotencyKey) throws Exception {
        var request = post("/api/v1/accounts/" + fromId + "/transfer")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"toAccountNo\":\"" + toAccountNo + "\",\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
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

    /** A persisted ADMIN user (created once), logged in over HTTP. */
    private String adminToken() throws Exception {
        if (adminCache != null) return adminCache;
        String email = "admin@ajoring.test";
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
