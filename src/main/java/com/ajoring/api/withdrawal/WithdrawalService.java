package com.ajoring.api.withdrawal;

import com.ajoring.api.account.Account;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.account.AccountType;
import com.ajoring.api.account.GlAccountRegistry;
import com.ajoring.api.audit.AuditService;
import com.ajoring.api.idempotency.IdempotencyService;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.ledger.Transfer;
import com.ajoring.api.ledger.TransferType;
import com.ajoring.api.member.MemberService;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.settings.SettingKey;
import com.ajoring.api.settings.SettingsService;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import com.ajoring.api.withdrawal.dto.CreateWithdrawalRequest;
import com.ajoring.api.withdrawal.dto.WithdrawalResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

/**
 * Member withdrawals with an optional approval workflow. A member requests a
 * withdrawal from one of their accounts; how it is handled is driven by two
 * admin-managed settings:
 *
 * <ul>
 *   <li>{@code withdrawals.approval_required} off - every request settles
 *       straight through;</li>
 *   <li>on, but the amount is at or under {@code withdrawals.auto_approve_limit}
 *       ({@code > 0}) - the request auto-settles;</li>
 *   <li>otherwise - the request waits PENDING for staff to approve or reject.</li>
 * </ul>
 *
 * <p>Money only ever moves through the {@link LedgerService} (as a WITHDRAWAL
 * transfer: member account to GL cash), so the double-entry invariant holds
 * exactly as for deposits, transfers and loans. A pending request reserves
 * nothing in the ledger; instead the available balance (balance minus other
 * pending requests) is checked at request time, and the ledger re-checks funds
 * when the request finally settles - an approval of a now-underfunded request
 * fails with INSUFFICIENT_FUNDS and rolls back cleanly.
 */
@Service
public class WithdrawalService {

    private static final Set<String> STAFF_ROLES = Set.of("TELLER", "LOAN_OFFICER", "ADMIN", "AUDITOR");
    private static final Set<AccountType> WITHDRAWABLE = Set.of(AccountType.SAVINGS, AccountType.SHARES);

    private final WithdrawalRequestRepository withdrawals;
    private final AccountRepository accounts;
    private final WithdrawalMapper mapper;
    private final MemberService members;
    private final LedgerService ledger;
    private final GlAccountRegistry glAccounts;
    private final SettingsService settings;
    private final AuditService audit;
    private final IdempotencyService idempotency;

    public WithdrawalService(WithdrawalRequestRepository withdrawals, AccountRepository accounts,
                             WithdrawalMapper mapper, MemberService members, LedgerService ledger,
                             GlAccountRegistry glAccounts, SettingsService settings, AuditService audit,
                             IdempotencyService idempotency) {
        this.withdrawals = withdrawals;
        this.accounts = accounts;
        this.mapper = mapper;
        this.members = members;
        this.ledger = ledger;
        this.glAccounts = glAccounts;
        this.settings = settings;
        this.audit = audit;
        this.idempotency = idempotency;
    }

    // --- request (member) ---

    @Transactional
    public WithdrawalResponse request(AuthPrincipal caller, CreateWithdrawalRequest dto, String idempotencyKey) {
        return idempotency.execute(caller.userId(), idempotencyKey, "withdrawal-request:" + dto.accountPublicId(), dto,
                201, () -> doRequest(caller, dto), WithdrawalResponse.class);
    }

    private WithdrawalResponse doRequest(AuthPrincipal caller, CreateWithdrawalRequest dto) {
        MemberResponse me = members.getMyProfile(caller);
        if (!"APPROVED".equals(me.kycStatus())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Complete KYC verification before requesting a withdrawal");
        }
        Account account = accounts.findByPublicId(dto.accountPublicId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (account.getMemberId() == null || !account.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only withdraw from your own accounts");
        }
        if (!WITHDRAWABLE.contains(account.getType())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "You can only withdraw from a SAVINGS or SHARES account");
        }

        // Don't let a member queue requests that together exceed what they hold:
        // available = balance - the sum of this account's still-pending requests.
        BigDecimal available = account.getBalance().subtract(withdrawals.pendingTotalForAccount(account.getId()));
        if (dto.amount().compareTo(available) > 0) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE,
                    "Amount exceeds your available balance of " + available.toPlainString());
        }

        WithdrawalRequest w = WithdrawalRequest.request(nextRequestNo(), me.id(), account.getId(),
                dto.amount(), dto.narration(), caller.userId());
        withdrawals.save(w);

        boolean approvalRequired = settings.bool(SettingKey.WITHDRAWALS_APPROVAL_REQUIRED);
        BigDecimal autoLimit = settings.decimal(SettingKey.WITHDRAWALS_AUTO_APPROVE_LIMIT);
        boolean settleNow = !approvalRequired
                || (autoLimit.signum() > 0 && dto.amount().compareTo(autoLimit) <= 0);

        if (settleNow) {
            String reference = postWithdrawal(w, account, caller.userId());
            w.settleAutomatically(reference);
            audit.record(caller.userId(), "WITHDRAWAL_SETTLE", "withdrawal_request", w.getId(), null,
                    Map.of("requestNo", w.getRequestNo(), "amount", w.getAmount(), "reference", reference,
                            "approvalRequired", approvalRequired));
        } else {
            audit.record(caller.userId(), "WITHDRAWAL_REQUEST", "withdrawal_request", w.getId(), null,
                    Map.of("requestNo", w.getRequestNo(), "amount", w.getAmount(), "accountId", account.getId()));
        }
        return mapper.toResponse(w, account.getAccountNo());
    }

    @Transactional
    public WithdrawalResponse cancel(AuthPrincipal caller, Long id) {
        WithdrawalRequest w = lock(id);
        MemberResponse me = members.getMyProfile(caller);
        if (!w.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only cancel your own withdrawal request");
        }
        w.cancel();
        audit.record(caller.userId(), "WITHDRAWAL_CANCEL", "withdrawal_request", w.getId(), null,
                Map.of("requestNo", w.getRequestNo()));
        return mapper.toResponse(w, accountNoOf(w.getAccountId()));
    }

    // --- maker-checker (staff) ---

    @PreAuthorize("hasAnyRole('TELLER','ADMIN')")
    @Transactional
    public WithdrawalResponse approve(AuthPrincipal caller, Long id, String idempotencyKey) {
        return idempotency.execute(caller.userId(), idempotencyKey, "withdrawal-approve:" + id, id,
                200, () -> doApprove(caller, id), WithdrawalResponse.class);
    }

    private WithdrawalResponse doApprove(AuthPrincipal caller, Long id) {
        WithdrawalRequest w = lock(id);
        Account account = accounts.findById(w.getAccountId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        // Post the cash (re-checks funds now; may fail INSUFFICIENT_FUNDS), then
        // record the decision. Both are in one transaction, so a failed approval
        // undoes the posting.
        String reference = postWithdrawal(w, account, caller.userId());
        w.approve(caller.userId(), reference);
        audit.record(caller.userId(), "WITHDRAWAL_APPROVE", "withdrawal_request", w.getId(), null,
                Map.of("requestNo", w.getRequestNo(), "amount", w.getAmount(), "reference", reference));
        return mapper.toResponse(w, account.getAccountNo());
    }

    @PreAuthorize("hasAnyRole('TELLER','ADMIN')")
    @Transactional
    public WithdrawalResponse reject(AuthPrincipal caller, Long id, String reason) {
        WithdrawalRequest w = lock(id);
        w.reject(caller.userId(), reason);
        audit.record(caller.userId(), "WITHDRAWAL_REJECT", "withdrawal_request", w.getId(), null,
                Map.of("requestNo", w.getRequestNo(), "reason", reason));
        return mapper.toResponse(w, accountNoOf(w.getAccountId()));
    }

    // --- reads ---

    @Transactional(readOnly = true)
    public PageResponse<WithdrawalResponse> listMyWithdrawals(AuthPrincipal caller, Pageable pageable) {
        MemberResponse me = members.getMyProfile(caller);
        Page<WithdrawalRequest> page = withdrawals.findByMemberIdOrderByCreatedAtDesc(me.id(), pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    @PreAuthorize("hasAnyRole('TELLER','ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<WithdrawalResponse> listAll(WithdrawalStatus status, Pageable pageable) {
        Page<WithdrawalRequest> page = (status == null)
                ? withdrawals.findAllByOrderByCreatedAtDesc(pageable)
                : withdrawals.findByStatusOrderByCreatedAtDesc(status, pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public WithdrawalResponse get(AuthPrincipal caller, Long id) {
        WithdrawalRequest w = withdrawals.findById(id)
                .orElseThrow(() -> new NotFoundException("Withdrawal request not found"));
        if (!isStaff(caller)) {
            MemberResponse me = members.getMyProfile(caller);
            if (!w.getMemberId().equals(me.id())) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "You may only access your own withdrawal requests");
            }
        }
        return toResponse(w);
    }

    // --- helpers ---

    private String postWithdrawal(WithdrawalRequest w, Account account, Long initiatedBy) {
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);
        String narration = (w.getNarration() == null || w.getNarration().isBlank())
                ? "Withdrawal " + w.getRequestNo()
                : w.getNarration();
        Transfer transfer = ledger.post(new LedgerService.Posting(
                account.getId(), glCashId, w.getAmount(), TransferType.WITHDRAWAL, narration, initiatedBy));
        return transfer.getReference();
    }

    private WithdrawalRequest lock(Long id) {
        return withdrawals.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Withdrawal request not found"));
    }

    private WithdrawalResponse toResponse(WithdrawalRequest w) {
        return mapper.toResponse(w, accountNoOf(w.getAccountId()));
    }

    private String accountNoOf(Long accountId) {
        return accounts.findById(accountId).map(Account::getAccountNo).orElse(null);
    }

    private String nextRequestNo() {
        return "WR" + String.format("%08d", withdrawals.nextRequestNoSequence());
    }

    private static boolean isStaff(AuthPrincipal caller) {
        return caller.roles().stream().anyMatch(STAFF_ROLES::contains);
    }
}
