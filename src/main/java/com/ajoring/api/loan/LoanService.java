package com.ajoring.api.loan;

import com.ajoring.api.account.Account;
import com.ajoring.api.account.AccountService;
import com.ajoring.api.account.AccountType;
import com.ajoring.api.account.GlAccountRegistry;
import com.ajoring.api.audit.AuditService;
import com.ajoring.api.idempotency.IdempotencyService;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.ledger.TransferType;
import com.ajoring.api.loan.dto.ApplyLoanRequest;
import com.ajoring.api.loan.dto.LoanResponse;
import com.ajoring.api.loan.dto.RepayLoanRequest;
import com.ajoring.api.member.MemberService;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The loan lifecycle, from application through maker-checker approval,
 * disbursement and repayment. All money movement is delegated to the ledger -
 * this service never touches a balance directly - so the double-entry invariant
 * is preserved for loans exactly as it is for deposits and transfers.
 *
 * <p>Disbursement posts two balanced transfers: the receivable
 * ({@code GL_LOAN_PRINCIPAL → LOAN}) and the cash to the member
 * ({@code GL_CASH → SAVINGS}). Each repayment posts up to three: the member's
 * payment ({@code SAVINGS → GL_CASH}), the principal retirement
 * ({@code LOAN → GL_LOAN_PRINCIPAL}), and interest income recognition
 * ({@code GL_CASH → GL_INTEREST_INCOME}). Disbursement and repayment accept an
 * Idempotency-Key, so a retried request moves money exactly once.
 */
@Service
public class LoanService {

    private static final Set<String> STAFF_ROLES = Set.of("TELLER", "LOAN_OFFICER", "ADMIN", "AUDITOR");

    private final LoanRepository loans;
    private final LoanInstallmentRepository installments;
    private final LoanScheduleGenerator scheduler;
    private final LoanProperties policy;
    private final LoanMapper mapper;
    private final MemberService members;
    private final AccountService accounts;
    private final GlAccountRegistry glAccounts;
    private final LedgerService ledger;
    private final AuditService audit;
    private final IdempotencyService idempotency;

    public LoanService(LoanRepository loans, LoanInstallmentRepository installments,
                       LoanScheduleGenerator scheduler, LoanProperties policy, LoanMapper mapper,
                       MemberService members, AccountService accounts, GlAccountRegistry glAccounts,
                       LedgerService ledger, AuditService audit, IdempotencyService idempotency) {
        this.loans = loans;
        this.installments = installments;
        this.scheduler = scheduler;
        this.policy = policy;
        this.mapper = mapper;
        this.members = members;
        this.accounts = accounts;
        this.glAccounts = glAccounts;
        this.ledger = ledger;
        this.audit = audit;
        this.idempotency = idempotency;
    }

    // --- application (member) ---

    @Transactional
    public LoanResponse apply(AuthPrincipal caller, ApplyLoanRequest request) {
        MemberResponse me = members.getMyProfile(caller);
        if (!"APPROVED".equals(me.kycStatus())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Complete KYC verification before applying for a loan");
        }
        requireWithinPolicy(request);

        Loan loan = Loan.apply(nextLoanNo(), me.id(), request.principal(), policy.annualRatePercent(),
                request.termMonths(), InterestMethod.FLAT, request.purpose(), caller.userId());
        loans.save(loan);
        audit.record(caller.userId(), "LOAN_APPLY", "loan", loan.getId(), null,
                Map.of("loanNo", loan.getLoanNo(), "principal", loan.getPrincipal(), "termMonths", loan.getTermMonths()));
        return mapper.toResponse(loan, List.of());
    }

    @Transactional
    public LoanResponse cancel(AuthPrincipal caller, UUID publicId) {
        Loan loan = lockLoan(requireLoanId(publicId));
        requireOwner(caller, loan);
        loan.cancel();
        audit.record(caller.userId(), "LOAN_CANCEL", "loan", loan.getId(), null, Map.of("status", loan.getStatus().name()));
        return response(loan);
    }

    // --- reads ---

    @Transactional(readOnly = true)
    public PageResponse<LoanResponse> listMyLoans(AuthPrincipal caller, Pageable pageable) {
        MemberResponse me = members.getMyProfile(caller);
        Page<Loan> page = loans.findByMemberIdOrderByCreatedAtDesc(me.id(), pageable);
        return PageResponse.from(page.map(loan -> mapper.toResponse(loan, List.of())));
    }

    @PreAuthorize("hasAnyRole('TELLER','LOAN_OFFICER','ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<LoanResponse> listLoans(LoanStatus status, Pageable pageable) {
        Page<Loan> page = (status == null)
                ? loans.findAll(pageable)
                : loans.findByStatusOrderByCreatedAtDesc(status, pageable);
        return PageResponse.from(page.map(loan -> mapper.toResponse(loan, List.of())));
    }

    /** The loan book at a glance for the admin loan-portfolio report. */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public LoanPortfolio loanPortfolio() {
        List<LoanStatusTotals> byStatus = loans.totalsByStatus();
        BigDecimal outstandingPrincipal = byStatus.stream()
                .map(LoanStatusTotals::outstandingPrincipal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal outstandingInterest = byStatus.stream()
                .map(LoanStatusTotals::outstandingInterest).reduce(BigDecimal.ZERO, BigDecimal::add);
        long totalLoans = byStatus.stream().mapToLong(LoanStatusTotals::count).sum();
        return new LoanPortfolio(byStatus, totalLoans, loans.totalPrincipalDisbursed(),
                outstandingPrincipal, outstandingInterest);
    }

    /** Every loan, newest first, for a CSV export (schedules omitted). */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<LoanResponse> exportLoans() {
        return loans.findAllByOrderByCreatedAtDesc().stream()
                .map(loan -> mapper.toResponse(loan, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public LoanResponse getLoan(AuthPrincipal caller, UUID publicId) {
        Loan loan = loans.findByPublicId(publicId).orElseThrow(() -> new NotFoundException("Loan not found"));
        requireAccessible(caller, loan);
        return response(loan);
    }

    // --- maker-checker (staff) ---

    @PreAuthorize("hasAnyRole('LOAN_OFFICER','ADMIN')")
    @Transactional
    public LoanResponse approve(AuthPrincipal caller, UUID publicId) {
        Loan loan = lockLoan(requireLoanId(publicId));
        loan.approve(caller.userId());
        audit.record(caller.userId(), "LOAN_APPROVE", "loan", loan.getId(), null, Map.of("status", loan.getStatus().name()));
        return response(loan);
    }

    @PreAuthorize("hasAnyRole('LOAN_OFFICER','ADMIN')")
    @Transactional
    public LoanResponse reject(AuthPrincipal caller, UUID publicId, String reason) {
        Loan loan = lockLoan(requireLoanId(publicId));
        loan.reject(caller.userId(), reason);
        audit.record(caller.userId(), "LOAN_REJECT", "loan", loan.getId(), null,
                Map.of("status", loan.getStatus().name(), "reason", reason));
        return response(loan);
    }

    // --- disbursement (staff) ---

    @PreAuthorize("hasAnyRole('TELLER','ADMIN')")
    @Transactional
    public LoanResponse disburse(AuthPrincipal caller, UUID publicId, String idempotencyKey) {
        Long id = requireLoanId(publicId);
        return idempotency.execute(caller.userId(), idempotencyKey, "loan-disburse:" + id, id,
                200, () -> doDisburse(caller, id), LoanResponse.class);
    }

    private LoanResponse doDisburse(AuthPrincipal caller, Long id) {
        Loan loan = lockLoan(id);

        // Resolve the accounts the postings need (reads first), then open the LOAN
        // account and flip the loan's state - which enforces status + maker-checker.
        // All in one transaction: any failure undoes the LOAN account we open here.
        Account savings = accounts.requireMemberAccountOfType(loan.getMemberId(), AccountType.SAVINGS);
        Long glLoanId = glAccounts.idOf(AccountType.GL_LOAN_PRINCIPAL);
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);

        BigDecimal totalInterest = scheduler.totalInterest(loan.getPrincipal(), loan.getAnnualRatePercent(), loan.getTermMonths());
        Account loanAccount = accounts.openLoanAccount(loan.getMemberId());
        loan.disburse(caller.userId(), loanAccount.getId(), totalInterest);

        // Record the receivable, then hand the cash to the member.
        ledger.post(new LedgerService.Posting(glLoanId, loanAccount.getId(), loan.getPrincipal(),
                TransferType.LOAN_DISBURSEMENT, "Loan " + loan.getLoanNo() + " principal", caller.userId()));
        ledger.post(new LedgerService.Posting(glCashId, savings.getId(), loan.getPrincipal(),
                TransferType.LOAN_DISBURSEMENT, "Loan " + loan.getLoanNo() + " disbursed", caller.userId()));

        LocalDate firstDue = LocalDate.now().plusMonths(1);
        List<LoanInstallment> schedule = scheduler
                .generate(loan.getPrincipal(), loan.getAnnualRatePercent(), loan.getTermMonths(), firstDue).stream()
                .map(d -> LoanInstallment.of(loan.getId(), d.installmentNo(), d.dueDate(), d.principalDue(), d.interestDue()))
                .toList();
        installments.saveAll(schedule);

        audit.record(caller.userId(), "LOAN_DISBURSE", "loan", loan.getId(), null,
                Map.of("principal", loan.getPrincipal(), "totalInterest", totalInterest,
                        "accountId", loanAccount.getId(), "savingsAccountId", savings.getId()));
        return mapper.toResponse(loan, schedule);
    }

    // --- repayment (owner or staff) ---

    @Transactional
    public LoanResponse repay(AuthPrincipal caller, UUID publicId, RepayLoanRequest request, String idempotencyKey) {
        Long id = requireLoanId(publicId);
        return idempotency.execute(caller.userId(), idempotencyKey, "loan-repay:" + id, request,
                200, () -> doRepay(caller, id, request), LoanResponse.class);
    }

    private LoanResponse doRepay(AuthPrincipal caller, Long id, RepayLoanRequest request) {
        Loan loan = lockLoan(id);
        requireAccessible(caller, loan);
        if (!loan.isActive()) {
            throw new BusinessException(ErrorCode.CONFLICT, "Loan is not open for repayment (it is " + loan.getStatus() + ")");
        }
        BigDecimal amount = request.amount();
        if (amount.compareTo(loan.totalOutstanding()) > 0) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Repayment exceeds the amount outstanding");
        }

        Account savings = accounts.requireMemberAccountOfType(loan.getMemberId(), AccountType.SAVINGS);
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);
        Long glLoanId = glAccounts.idOf(AccountType.GL_LOAN_PRINCIPAL);
        Long glInterestId = glAccounts.idOf(AccountType.GL_INTEREST_INCOME);

        // Allocate the payment across the schedule, interest first, earliest first.
        List<LoanInstallment> schedule = installments.findByLoanIdOrderByInstallmentNoAsc(loan.getId());
        BigDecimal remaining = amount;
        BigDecimal interestPortion = BigDecimal.ZERO;
        BigDecimal principalPortion = BigDecimal.ZERO;
        for (LoanInstallment inst : schedule) {
            if (remaining.signum() == 0) break;
            if (inst.isSettled()) continue;
            LoanInstallment.Allocation a = inst.allocate(remaining);
            interestPortion = interestPortion.add(a.interest());
            principalPortion = principalPortion.add(a.principal());
            remaining = remaining.subtract(a.total());
        }

        // The member pays from savings (may fail with INSUFFICIENT_FUNDS); then we
        // retire principal and recognise interest income - three balanced transfers.
        ledger.post(new LedgerService.Posting(savings.getId(), glCashId, amount,
                TransferType.REPAYMENT, "Loan " + loan.getLoanNo() + " repayment", caller.userId()));
        if (principalPortion.signum() > 0) {
            ledger.post(new LedgerService.Posting(loan.getAccountId(), glLoanId, principalPortion,
                    TransferType.REPAYMENT, "Loan " + loan.getLoanNo() + " principal", caller.userId()));
        }
        if (interestPortion.signum() > 0) {
            ledger.post(new LedgerService.Posting(glCashId, glInterestId, interestPortion,
                    TransferType.REPAYMENT, "Loan " + loan.getLoanNo() + " interest", caller.userId()));
        }

        loan.applyRepayment(interestPortion, principalPortion);
        installments.saveAll(schedule);
        audit.record(caller.userId(), "LOAN_REPAY", "loan", loan.getId(), null,
                Map.of("amount", amount, "interest", interestPortion, "principal", principalPortion,
                        "status", loan.getStatus().name()));
        return mapper.toResponse(loan, schedule);
    }

    // --- helpers ---

    private void requireWithinPolicy(ApplyLoanRequest request) {
        if (request.principal().compareTo(policy.minPrincipal()) < 0
                || request.principal().compareTo(policy.maxPrincipal()) > 0) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE,
                    "Principal must be between " + policy.minPrincipal() + " and " + policy.maxPrincipal());
        }
        if (request.termMonths() < policy.minTermMonths() || request.termMonths() > policy.maxTermMonths()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE,
                    "Term must be between " + policy.minTermMonths() + " and " + policy.maxTermMonths() + " months");
        }
    }

    private Loan lockLoan(Long id) {
        return loans.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Loan not found"));
    }

    /** Resolve a loan's internal id from its public reference. */
    private Long requireLoanId(UUID publicId) {
        return loans.findByPublicId(publicId).map(Loan::getId)
                .orElseThrow(() -> new NotFoundException("Loan not found"));
    }

    private LoanResponse response(Loan loan) {
        return mapper.toResponse(loan, installments.findByLoanIdOrderByInstallmentNoAsc(loan.getId()));
    }

    private void requireAccessible(AuthPrincipal caller, Loan loan) {
        if (isStaff(caller)) {
            return;
        }
        MemberResponse me = members.getMyProfile(caller);
        if (!loan.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only access your own loans");
        }
    }

    private void requireOwner(AuthPrincipal caller, Loan loan) {
        MemberResponse me = members.getMyProfile(caller);
        if (!loan.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only cancel your own loan");
        }
    }

    private String nextLoanNo() {
        return "LN" + String.format("%08d", loans.nextLoanNoSequence());
    }

    private static boolean isStaff(AuthPrincipal caller) {
        return caller.roles().stream().anyMatch(STAFF_ROLES::contains);
    }
}
