package com.ajoring.api.payments;

import com.ajoring.api.account.Account;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.account.AccountType;
import com.ajoring.api.account.GlAccountRegistry;
import com.ajoring.api.audit.AuditService;
import com.ajoring.api.ledger.LedgerService;
import com.ajoring.api.ledger.Transfer;
import com.ajoring.api.ledger.TransferType;
import com.ajoring.api.member.MemberService;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.payments.dto.FundingInitResponse;
import com.ajoring.api.payments.dto.FundingResponse;
import com.ajoring.api.payments.dto.InitFundingRequest;
import com.ajoring.api.settings.SettingKey;
import com.ajoring.api.settings.SettingsService;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Account funding through a payment gateway. A member starts a payment; the
 * active gateway (an admin setting) hosts the checkout; the confirming webhook
 * credits the member's account through the ledger - exactly once.
 *
 * <p>The webhook is the authority for money movement, never the browser
 * redirect: only {@link #handleWebhook}, after the provider's signature checks
 * out, posts the ledger credit, and it does so under a row lock with a
 * PENDING-to-SUCCESS guard so a replayed delivery cannot double-credit. The
 * amount on the event must equal the amount we recorded, or no credit is made.
 */
@Service
public class FundingService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final Set<AccountType> FUNDABLE = Set.of(AccountType.SAVINGS, AccountType.SHARES);

    private final FundingTransactionRepository funding;
    private final PaymentGatewayRegistry registry;
    private final PaymentProperties properties;
    private final SettingsService settings;
    private final AccountRepository accounts;
    private final MemberService members;
    private final LedgerService ledger;
    private final GlAccountRegistry glAccounts;
    private final AuditService audit;

    public FundingService(FundingTransactionRepository funding, PaymentGatewayRegistry registry,
                          PaymentProperties properties, SettingsService settings, AccountRepository accounts,
                          MemberService members, LedgerService ledger, GlAccountRegistry glAccounts,
                          AuditService audit) {
        this.funding = funding;
        this.registry = registry;
        this.properties = properties;
        this.settings = settings;
        this.accounts = accounts;
        this.members = members;
        this.ledger = ledger;
        this.glAccounts = glAccounts;
        this.audit = audit;
    }

    // --- start a payment (member) ---

    @Transactional
    public FundingInitResponse initialize(AuthPrincipal caller, InitFundingRequest request) {
        if (!settings.bool(SettingKey.PAYMENTS_FUNDING_ENABLED)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Account funding is currently disabled");
        }
        PaymentGateway gateway = registry.active();

        MemberResponse me = members.getMyProfile(caller);
        if (!"APPROVED".equals(me.kycStatus())) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Complete KYC verification before funding your account");
        }
        Account account = accounts.findByPublicId(request.accountPublicId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (account.getMemberId() == null || !account.getMemberId().equals(me.id())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "You may only fund your own accounts");
        }
        if (!FUNDABLE.contains(account.getType())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "You can only fund a SAVINGS or SHARES account");
        }

        String reference = newReference();
        FundingTransaction tx = FundingTransaction.initiate(
                reference, gateway.name(), me.id(), account.getId(), request.amount(), caller.userId());
        funding.save(tx);

        // Hand off to the provider. A failure here rolls back the PENDING row.
        PaymentGateway.Init init = gateway.initialize(new PaymentGateway.Context(
                reference, request.amount(), caller.email(), properties.callbackUrl()));
        tx.recordGatewayReference(init.gatewayReference());

        audit.record(caller.userId(), "FUNDING_INIT", "funding_transaction", tx.getId(), null,
                Map.of("reference", reference, "gateway", gateway.name().name(), "amount", request.amount()));
        return new FundingInitResponse(reference, gateway.name(), init.authorizationUrl());
    }

    // --- settle a payment (gateway webhook; unauthenticated, signature-verified) ---

    @Transactional
    public void handleWebhook(GatewayName name, String rawBody, Map<String, String> headers) {
        PaymentGateway gateway = registry.byName(name);
        PaymentGateway.Event event = gateway.parseWebhook(rawBody, headers); // throws FORBIDDEN on bad signature
        if (event == null || event.reference() == null) {
            return; // authentic, but not a payment event we act on
        }

        Optional<FundingTransaction> found = funding.findByReferenceForUpdate(event.reference());
        if (found.isEmpty()) {
            return; // unknown reference: acknowledge and ignore
        }
        FundingTransaction tx = found.get();

        if (!event.successful()) {
            tx.markFailed();
            return;
        }
        if (!tx.isPending()) {
            return; // already settled: idempotent no-op
        }
        if (event.amountNaira().compareTo(tx.getAmount()) != 0) {
            // The paid amount does not match what we initialized: do not credit.
            audit.record(tx.getInitiatedBy(), "FUNDING_AMOUNT_MISMATCH", "funding_transaction", tx.getId(),
                    Map.of("expected", tx.getAmount()), Map.of("paid", event.amountNaira()));
            return;
        }

        Account account = accounts.findById(tx.getAccountId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Long glCashId = glAccounts.idOf(AccountType.GL_CASH);
        Transfer transfer = ledger.post(new LedgerService.Posting(
                glCashId, account.getId(), tx.getAmount(), TransferType.DEPOSIT,
                "Funding " + tx.getReference(), tx.getInitiatedBy()));
        tx.markSuccess(transfer.getReference());

        audit.record(tx.getInitiatedBy(), "FUNDING_SUCCESS", "funding_transaction", tx.getId(), null,
                Map.of("reference", tx.getReference(), "amount", tx.getAmount(),
                        "transferReference", transfer.getReference()));
    }

    // --- reads (member) ---

    @Transactional(readOnly = true)
    public PageResponse<FundingResponse> listMine(AuthPrincipal caller, Pageable pageable) {
        MemberResponse me = members.getMyProfile(caller);
        return PageResponse.from(funding.findByMemberIdOrderByCreatedAtDesc(me.id(), pageable)
                .map(FundingService::toResponse));
    }

    private static FundingResponse toResponse(FundingTransaction f) {
        return new FundingResponse(f.getId(), f.getReference(), f.getGateway(), f.getAccountId(),
                f.getAmount(), f.getStatus(), f.getTransferReference(), f.getPaidAt(), f.getCreatedAt());
    }

    private String newReference() {
        return "FND-" + OffsetDateTime.now(ZoneOffset.UTC).format(STAMP)
                + "-" + String.format("%04d", RANDOM.nextInt(10_000));
    }
}
