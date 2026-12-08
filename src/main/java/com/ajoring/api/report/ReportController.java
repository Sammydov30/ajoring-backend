package com.ajoring.api.report;

import com.ajoring.api.account.TrialBalanceRow;
import com.ajoring.api.loan.dto.LoanResponse;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.report.dto.LoanPortfolioReport;
import com.ajoring.api.report.dto.MemberPortfolioReport;
import com.ajoring.api.report.dto.TrialBalanceResponse;
import com.ajoring.api.shared.web.Csv;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Admin reports: member and loan portfolios, the trial balance, and CSV exports.
 * Every endpoint reads through {@link ReportService}; authorisation
 * (ADMIN/AUDITOR) is enforced on the underlying module services.
 */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports")
@SecurityRequirement(name = "bearerAuth")
public class ReportController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/trial-balance")
    @Operation(summary = "Trial balance: account balances in debit/credit columns (ADMIN/AUDITOR)")
    public TrialBalanceResponse trialBalance() {
        return reportService.trialBalance();
    }

    @GetMapping("/trial-balance.csv")
    @Operation(summary = "Trial balance as CSV (ADMIN/AUDITOR)")
    public ResponseEntity<String> trialBalanceCsv() {
        TrialBalanceResponse tb = reportService.trialBalance();
        List<List<String>> rows = tb.lines().stream()
                .map(r -> List.of(r.account(), r.generalLedger() ? "GL" : "MEMBER",
                        r.debit().toPlainString(), r.credit().toPlainString()))
                .toList();
        List<List<String>> body = new java.util.ArrayList<>(rows);
        body.add(List.of("TOTAL", "", tb.totalDebit().toPlainString(), tb.totalCredit().toPlainString()));
        String csv = Csv.of(List.of("Account", "Category", "Debit", "Credit"), body);
        return csv("trial-balance", csv);
    }

    @GetMapping("/members")
    @Operation(summary = "Member portfolio report (ADMIN/AUDITOR)")
    public MemberPortfolioReport members() {
        return reportService.memberPortfolio();
    }

    @GetMapping("/members.csv")
    @Operation(summary = "Full member list as CSV (ADMIN/AUDITOR)")
    public ResponseEntity<String> membersCsv() {
        List<List<String>> rows = reportService.exportMembers().stream()
                .map(ReportController::memberRow)
                .toList();
        String csv = Csv.of(
                List.of("MemberNo", "FirstName", "LastName", "KycStatus", "DateOfBirth", "CreatedAt"), rows);
        return csv("members", csv);
    }

    @GetMapping("/loans")
    @Operation(summary = "Loan portfolio report (ADMIN/AUDITOR)")
    public LoanPortfolioReport loans() {
        return reportService.loanPortfolio();
    }

    @GetMapping("/loans.csv")
    @Operation(summary = "Full loan list as CSV (ADMIN/AUDITOR)")
    public ResponseEntity<String> loansCsv() {
        List<List<String>> rows = reportService.exportLoans().stream()
                .map(ReportController::loanRow)
                .toList();
        String csv = Csv.of(
                List.of("LoanNo", "MemberId", "Status", "Principal", "AnnualRatePercent", "TermMonths",
                        "TotalInterest", "OutstandingPrincipal", "OutstandingInterest", "TotalOutstanding",
                        "DisbursedAt", "CreatedAt"),
                rows);
        return csv("loans", csv);
    }

    private static List<String> memberRow(MemberResponse m) {
        return java.util.Arrays.asList(
                m.memberNo(), m.firstName(), m.lastName(), m.kycStatus(),
                str(m.dateOfBirth()), str(m.createdAt()));
    }

    private static List<String> loanRow(LoanResponse l) {
        return java.util.Arrays.asList(
                l.loanNo(), str(l.memberId()), str(l.status()),
                l.principal().toPlainString(), l.annualRatePercent().toPlainString(), String.valueOf(l.termMonths()),
                l.totalInterest().toPlainString(), l.outstandingPrincipal().toPlainString(),
                l.outstandingInterest().toPlainString(), l.totalOutstanding().toPlainString(),
                str(l.disbursedAt()), str(l.createdAt()));
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }

    private static ResponseEntity<String> csv(String name, String body) {
        String filename = name + "-" + LocalDate.now() + ".csv";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).contentType(CSV).body(body);
    }
}
