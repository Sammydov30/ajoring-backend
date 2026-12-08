package com.ajoring.api.report;

import com.ajoring.api.account.AccountService;
import com.ajoring.api.account.AccountType;
import com.ajoring.api.account.AccountTypeTotal;
import com.ajoring.api.account.TrialBalanceRow;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.loan.LoanPortfolio;
import com.ajoring.api.loan.LoanService;
import com.ajoring.api.loan.dto.LoanResponse;
import com.ajoring.api.member.MemberService;
import com.ajoring.api.member.MemberStats;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.report.dto.LoanPortfolioReport;
import com.ajoring.api.report.dto.MemberPortfolioReport;
import com.ajoring.api.report.dto.TrialBalanceResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Composes the admin reports from the owning modules' read models. Holds no data
 * of its own and never touches another module's repository; each underlying
 * service enforces the ADMIN/AUDITOR authorisation.
 */
@Service
public class ReportService {

    private final AccountService accounts;
    private final MemberService members;
    private final LoanService loans;
    private final LedgerService ledger;

    public ReportService(AccountService accounts, MemberService members, LoanService loans, LedgerService ledger) {
        this.accounts = accounts;
        this.members = members;
        this.loans = loans;
        this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public TrialBalanceResponse trialBalance() {
        List<TrialBalanceRow> lines = ledger.trialBalance();
        BigDecimal totalDebit = lines.stream().map(TrialBalanceRow::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = lines.stream().map(TrialBalanceRow::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TrialBalanceResponse(lines, totalDebit, totalCredit, ledger.isBalanced(), OffsetDateTime.now());
    }

    @Transactional(readOnly = true)
    public MemberPortfolioReport memberPortfolio() {
        MemberStats stats = members.memberStats();
        Map<AccountType, BigDecimal> totals = accounts.memberBalanceByType().stream()
                .collect(Collectors.toMap(AccountTypeTotal::type, AccountTypeTotal::balance));
        return new MemberPortfolioReport(
                stats.total(), stats.pending(), stats.approved(), stats.rejected(),
                totals.getOrDefault(AccountType.SAVINGS, BigDecimal.ZERO),
                totals.getOrDefault(AccountType.SHARES, BigDecimal.ZERO),
                OffsetDateTime.now());
    }

    @Transactional(readOnly = true)
    public LoanPortfolioReport loanPortfolio() {
        LoanPortfolio p = loans.loanPortfolio();
        return new LoanPortfolioReport(
                p.byStatus(), p.totalLoans(), p.principalDisbursed(),
                p.outstandingPrincipal(), p.outstandingInterest(), OffsetDateTime.now());
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> exportMembers() {
        return members.exportMembers();
    }

    @Transactional(readOnly = true)
    public List<LoanResponse> exportLoans() {
        return loans.exportLoans();
    }
}
