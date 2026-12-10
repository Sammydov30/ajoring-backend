package com.ajoring.api.report;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.audit.AuditLogRepository;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.idempotency.IdempotencyRepository;
import com.ajoring.api.ledger.LedgerEntryRepository;
import com.ajoring.api.ledger.TransferRepository;
import com.ajoring.api.loan.LoanInstallmentRepository;
import com.ajoring.api.loan.LoanRepository;
import com.ajoring.api.member.MemberRepository;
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

import java.util.EnumSet;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 6: admin reports and the audit viewer. Verifies the trial balance
 * reconciles (total debits == total credits) off real ledger movement, that the
 * member and loan portfolios aggregate correctly, that CSV exports download with
 * the right content type, that the audit viewer returns records, and that all of
 * it is restricted to compliance roles (ADMIN/AUDITOR), never a plain member.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReportIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired TransferRepository transferRepository;
    @Autowired IdempotencyRepository idempotencyRepository;
    @Autowired LoanRepository loanRepository;
    @Autowired LoanInstallmentRepository loanInstallmentRepository;
    @Autowired AuditLogRepository auditLogRepository;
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
        memberRepository.deleteAll();
        auditLogRepository.deleteAll();
    }

    @Test
    void trial_balance_reconciles_off_real_ledger_movement() throws Exception {
        String member = approvedMemberToken("tb-member@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "50000.00").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/reports/trial-balance").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced", is(true)))
                .andExpect(jsonPath("$.totalDebit", is(50000.00)))
                .andExpect(jsonPath("$.totalCredit", is(50000.00)))
                .andExpect(jsonPath("$.lines.length()", greaterThanOrEqualTo(2)));
    }

    @Test
    void member_portfolio_counts_members_and_aggregates_savings() throws Exception {
        String member = approvedMemberToken("mp-member@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "50000.00").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/reports/members").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMembers", is(1)))
                .andExpect(jsonPath("$.approvedKyc", is(1)))
                .andExpect(jsonPath("$.totalSavings", is(50000.00)))
                .andExpect(jsonPath("$.totalShares", is(0)));
    }

    @Test
    void loan_portfolio_reports_outstanding_balances() throws Exception {
        String member = approvedMemberToken("lp-member@ajoring.test");
        openSavings(member);
        String loanId = applyLoan(member, "120000.00", 12);
        approveLoan(adminToken(), loanId).andExpect(status().isOk());
        disburse(adminToken(), loanId).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/reports/loans").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLoans", is(1)))
                .andExpect(jsonPath("$.principalDisbursed", is(120000.00)))
                .andExpect(jsonPath("$.outstandingPrincipal", is(120000.00)))
                .andExpect(jsonPath("$.outstandingInterest", is(14400.00)))
                .andExpect(jsonPath("$.byStatus[0].status", is("DISBURSED")));
    }

    @Test
    void trial_balance_csv_downloads_with_csv_content_type_and_a_totals_row() throws Exception {
        String member = approvedMemberToken("csv-member@ajoring.test");
        String savingsId = openSavings(member);
        deposit(adminToken(), savingsId, "25000.00").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/reports/trial-balance.csv").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(content().string(containsString("Account,Category,Debit,Credit")))
                .andExpect(content().string(containsString("TOTAL")));
    }

    @Test
    void audit_viewer_returns_records_for_admin() throws Exception {
        approvedMemberToken("audit-member@ajoring.test"); // KYC approval writes an audit row

        mockMvc.perform(get("/api/v1/audit").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.content[0].action").exists());
    }

    @Test
    void an_auditor_may_read_reports() throws Exception {
        mockMvc.perform(get("/api/v1/reports/members").header("Authorization", "Bearer " + auditorToken()))
                .andExpect(status().isOk());
    }

    @Test
    void a_member_cannot_read_reports_or_the_audit_trail() throws Exception {
        String member = approvedMemberToken("nosy@ajoring.test");

        mockMvc.perform(get("/api/v1/reports/trial-balance").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/reports/loans.csv").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit").header("Authorization", "Bearer " + member))
                .andExpect(status().isForbidden());
    }

    // --- helpers ---

    private String openSavings(String token) throws Exception {
        String json = mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private org.springframework.test.web.servlet.ResultActions deposit(String token, String accountId, String amount)
            throws Exception {
        return mockMvc.perform(post("/api/v1/accounts/" + accountId + "/deposit")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private String applyLoan(String token, String principal, int termMonths) throws Exception {
        String json = mockMvc.perform(post("/api/v1/loans")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"principal\":" + principal + ",\"termMonths\":" + termMonths + ",\"purpose\":\"Business\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("publicId").asText();
    }

    private org.springframework.test.web.servlet.ResultActions approveLoan(String token, String loanId) throws Exception {
        return mockMvc.perform(post("/api/v1/loans/" + loanId + "/approve").header("Authorization", "Bearer " + token));
    }

    private org.springframework.test.web.servlet.ResultActions disburse(String token, String loanId) throws Exception {
        return mockMvc.perform(post("/api/v1/loans/" + loanId + "/disburse").header("Authorization", "Bearer " + token));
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
        String email = "report-admin@ajoring.test";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"),
                    EnumSet.of(Role.ADMIN, Role.MEMBER)));
        }
        adminCache = login(email);
        return adminCache;
    }

    private String auditorCache;

    private String auditorToken() throws Exception {
        if (auditorCache != null) return auditorCache;
        String email = "report-auditor@ajoring.test";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"),
                    EnumSet.of(Role.AUDITOR)));
        }
        auditorCache = login(email);
        return auditorCache;
    }
}
