package com.ajoring.api.account;

import com.ajoring.api.account.dto.AccountResponse;
import com.ajoring.api.account.dto.MoneyRequest;
import com.ajoring.api.account.dto.StatementLineResponse;
import com.ajoring.api.account.dto.TransactionLineResponse;
import com.ajoring.api.account.dto.TransactionReceipt;
import com.ajoring.api.account.dto.TransferRequest;
import com.ajoring.api.ledger.MemberTransaction;
import com.ajoring.api.audit.AuditService;
import com.ajoring.api.idempotency.IdempotencyService;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.ledger.Transfer;
import com.ajoring.api.ledger.TransferType;
import com.ajoring.api.member.MemberService;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ConflictException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AccountService {

    private static final Set<String> STAFF_ROLES = Set.of("TELLER", "LOAN_OFFICER", "ADMIN", "AUDITOR");
    private static final Set<AccountType> MEMBER_OPENABLE = Set.of(AccountType.SAVINGS, AccountType.SHARES);

    private final AccountRepository accounts;
    private final AccountMapper mapper;
    private final NubanGenerator nuban;
    private final MemberService members;
    private final LedgerService ledger;
    private final AuditService audit;
    private final IdempotencyService idempotency;
    private final GlAccountRegistry glAccounts;

    public AccountService(AccountRepository accounts, AccountMapper mapper, NubanGenerator nuban,
                          MemberService members, LedgerService ledger, AuditService audit,
                          IdempotencyService idempotency, GlAccountRegistry glAccounts) {
        this.accounts = accounts;
        this.mapper = mapper;
        this.nuban = nuban;
        this.members = members;
        this.ledger = ledger;
        this.audit = audit;
        this.idempotency = idempotency;
        this.glAccounts = glAccounts;
    }

    @Transactional
    public AccountResponse openMyAccount(AuthPrincipal caller, AccountType type) {
        if (!MEMBER_OPENABLE.contains(type)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "You can only open a SAVINGS or SHARES account");
        }
        MemberResponse me = members.getMyProfile(caller);
        if (!"APPROVED".equals(me.kycStatus())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Complete KYC verification before opening an account");
        }
        if (accounts.existsByMemberIdAndType(me.id(), type)) {
            throw new ConflictException("You already have a " + type + " account");
        }
        Account account = Account.openForMember(nextAccountNo(), me.id(), type);
        accounts.save(account);
        return mapper.toResponse(account);
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> listMyAccounts(AuthPrincipal caller) {
        MemberResponse me = members.getMyProfile(caller);
        return asPage(accounts.findByMemberIdOrderByCreatedAtAsc(me.id()));
    }

    /** List a given member's accounts. Staff only - the teller/loan desk works member-first. */
    @PreAuthorize("hasAnyRole('TELLER','LOAN_OFFICER','ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> listMemberAccounts(UUID memberPublicId) {
        Long memberId = members.requireMemberIdByPublicId(memberPublicId);
        return asPage(accounts.findByMemberIdOrderByCreatedAtAsc(memberId));
    }

    private PageResponse<AccountResponse> asPage(java.util.List<Account> list) {
        var content = list.stream().map(mapper::toResponse).toList();
        return new PageResponse<>(content, 0, content.size(), content.size(), 1);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(AuthPrincipal caller, UUID publicId) {
        return mapper.toResponse(requireAccessibleAccount(caller, requireAccountId(publicId)));
    }

    @Transactional(readOnly = true)
    public PageResponse<StatementLineResponse> statement(AuthPrincipal caller, UUID publicId, Pageable pageable) {
        Account account = requireAccessibleAccount(caller, requireAccountId(publicId));
        var page = ledger.statement(account.getId(), pageable).map(mapper::toResponse);
        return PageResponse.from(page);
    }

    /** The caller's transactions across all their own accounts, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<TransactionLineResponse> myTransactions(AuthPrincipal caller, Pageable pageable) {
        MemberResponse me = members.getMyProfile(caller);
        // Exclude the internal LOAN control account: its bookkeeping entries
        // (disbursement credit, principal retirement) mirror the member's savings
        // movements and would otherwise show the same event twice in the feed.
        List<Long> accountIds = accounts.findByMemberIdOrderByCreatedAtAsc(me.id()).stream()
                .filter(a -> a.getType() != AccountType.LOAN)
                .map(Account::getId).toList();
        return PageResponse.from(ledger.memberTransactions(accountIds, pageable).map(AccountService::toTransactionLine));
    }

    private static TransactionLineResponse toTransactionLine(MemberTransaction t) {
        return new TransactionLineResponse(t.accountNo(), t.accountType(), t.reference(), t.type(),
                t.direction(), t.amount(), t.balanceAfter(), t.narration(), t.postedAt());
    }

    @PreAuthorize("hasAnyRole('TELLER','ADMIN')")
    @Transactional
    public TransactionReceipt deposit(AuthPrincipal caller, UUID publicId, MoneyRequest request, String idempotencyKey) {
        Long accountId = requireAccountId(publicId);
        return idempotency.execute(caller.userId(), idempotencyKey, "deposit:" + accountId, request,
                200, () -> doDeposit(caller, accountId, request), TransactionReceipt.class);
    }

    private TransactionReceipt doDeposit(AuthPrincipal caller, Long accountId, MoneyRequest request) {
        Account account = requireMemberAccount(accountId);
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);
        Transfer transfer = ledger.post(new LedgerService.Posting(
                glCashId, account.getId(), request.amount(), TransferType.DEPOSIT,
                request.narration(), caller.userId()));
        audit.record(caller.userId(), "DEPOSIT", "account", account.getId(),
                Map.of("amount", request.amount()), Map.of("reference", transfer.getReference()));
        return receipt(transfer, reloadBalance(accountId));
    }

    @PreAuthorize("hasAnyRole('TELLER','ADMIN')")
    @Transactional
    public TransactionReceipt withdraw(AuthPrincipal caller, UUID publicId, MoneyRequest request, String idempotencyKey) {
        Long accountId = requireAccountId(publicId);
        return idempotency.execute(caller.userId(), idempotencyKey, "withdrawal:" + accountId, request,
                200, () -> doWithdraw(caller, accountId, request), TransactionReceipt.class);
    }

    private TransactionReceipt doWithdraw(AuthPrincipal caller, Long accountId, MoneyRequest request) {
        Account account = requireMemberAccount(accountId);
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);
        Transfer transfer = ledger.post(new LedgerService.Posting(
                account.getId(), glCashId, request.amount(), TransferType.WITHDRAWAL,
                request.narration(), caller.userId()));
        audit.record(caller.userId(), "WITHDRAWAL", "account", account.getId(),
                Map.of("amount", request.amount()), Map.of("reference", transfer.getReference()));
        return receipt(transfer, reloadBalance(accountId));
    }

    /**
     * Move money from the caller's own account to another member's account, by
     * NUBAN. Idempotent when an Idempotency-Key is supplied.
     */
    @Transactional
    public TransactionReceipt transfer(AuthPrincipal caller, UUID fromAccountPublicId, TransferRequest request, String idempotencyKey) {
        Long fromAccountId = requireAccountId(fromAccountPublicId);
        return idempotency.execute(caller.userId(), idempotencyKey, "transfer:" + fromAccountId, request,
                200, () -> doTransfer(caller, fromAccountId, request), TransactionReceipt.class);
    }

    private TransactionReceipt doTransfer(AuthPrincipal caller, Long fromAccountId, TransferRequest request) {
        Account from = requireAccessibleAccount(caller, fromAccountId);
        if (!from.getType().isMemberAccount()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "You can only transfer from a member account");
        }
        Account to = accounts.findByAccountNo(request.toAccountNo())
                .orElseThrow(() -> new NotFoundException("Destination account not found"));
        if (!to.getType().isMemberAccount()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Destination is not a member account");
        }
        if (from.getId().equals(to.getId())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Cannot transfer to the same account");
        }
        Transfer transfer = ledger.post(new LedgerService.Posting(
                from.getId(), to.getId(), request.amount(), TransferType.TRANSFER,
                request.narration(), caller.userId()));
        audit.record(caller.userId(), "TRANSFER", "account", from.getId(),
                Map.of("amount", request.amount(), "toAccountNo", to.getAccountNo()),
                Map.of("reference", transfer.getReference()));
        return receipt(transfer, reloadBalance(from.getId()));
    }

    // --- helpers ---

    /** Resolve an account's internal id from its public reference. */
    private Long requireAccountId(UUID publicId) {
        return accounts.findByPublicId(publicId).map(Account::getId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }

    private Account requireAccessibleAccount(AuthPrincipal caller, Long id) {
        Account account = accounts.findById(id).orElseThrow(() -> new NotFoundException("Account not found"));
        if (isStaff(caller)) {
            return account;
        }
        MemberResponse me = members.getMyProfile(caller);
        if (account.getMemberId() == null || !account.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only access your own accounts");
        }
        return account;
    }

    private Account requireMemberAccount(Long id) {
        Account account = accounts.findById(id).orElseThrow(() -> new NotFoundException("Account not found"));
        if (!account.getType().isMemberAccount()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Not a member account");
        }
        return account;
    }

    /** Opens the dedicated LOAN account that holds a loan's outstanding principal. Called at disbursement. */
    @Transactional
    public Account openLoanAccount(Long memberId) {
        return accounts.save(Account.openForMember(nextAccountNo(), memberId, AccountType.LOAN));
    }

    /** The member's single account of a given type (e.g. SAVINGS), for disbursement/repayment. */
    @Transactional(readOnly = true)
    public Account requireMemberAccountOfType(Long memberId, AccountType type) {
        return accounts.findFirstByMemberIdAndTypeOrderByCreatedAtAsc(memberId, type)
                .orElseThrow(() -> new BusinessException(ErrorCode.BUSINESS_RULE,
                        "Member has no active " + type + " account"));
    }

    /** Summed member balances by account type, for the member-portfolio report. */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<AccountTypeTotal> memberBalanceByType() {
        return accounts.memberBalanceTotals();
    }

    private BigDecimal reloadBalance(Long accountId) {
        return accounts.findById(accountId).map(Account::getBalance).orElse(BigDecimal.ZERO);
    }

    private static TransactionReceipt receipt(Transfer t, BigDecimal balance) {
        return new TransactionReceipt(t.getReference(), t.getType(), t.getAmount(), balance, t.getCreatedAt());
    }

    private String nextAccountNo() {
        return nuban.forSerial(accounts.nextAccountSerial());
    }

    private static boolean isStaff(AuthPrincipal caller) {
        return caller.roles().stream().anyMatch(STAFF_ROLES::contains);
    }
}
