package com.ajoring.api.ledger;

import com.ajoring.api.account.Account;
import com.ajoring.api.account.AccountRepository;
import com.ajoring.api.account.TrialBalanceRow;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * The one place that moves money. Every call writes, in a single transaction, a
 * transfer row plus exactly one DEBIT and one CREDIT ledger entry of equal
 * amount, and updates both balances - so {@code SUM(debits) = SUM(credits)}
 * always holds. Nothing else in the system changes {@code accounts.balance}.
 */
@Service
public class LedgerService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerEntryRepository entries;

    public LedgerService(AccountRepository accounts, TransferRepository transfers, LedgerEntryRepository entries) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.entries = entries;
    }

    /** A request to move {@code amount} from one account to another. */
    public record Posting(
            Long fromAccountId,
            Long toAccountId,
            BigDecimal amount,
            TransferType type,
            String narration,
            Long initiatedBy
    ) {
    }

    /**
     * Post a double-entry movement. Accounts are locked in ascending id order to
     * avoid deadlocks; the whole method is one transaction, so a failure anywhere
     * leaves no partial change.
     */
    @Transactional
    public Transfer post(Posting p) {
        if (p.amount() == null || p.amount().signum() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Amount must be positive");
        }
        if (p.fromAccountId().equals(p.toAccountId())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Source and destination must differ");
        }

        // Lock in a consistent order (lower id first) regardless of direction.
        long firstId = Math.min(p.fromAccountId(), p.toAccountId());
        long secondId = Math.max(p.fromAccountId(), p.toAccountId());
        Account first = lock(firstId);
        Account second = lock(secondId);
        Account from = p.fromAccountId() == firstId ? first : second;
        Account to = p.fromAccountId() == firstId ? second : first;

        Transfer transfer = transfers.save(Transfer.completed(
                newReference(p.type()), p.type(), from.getId(), to.getId(),
                p.amount(), p.narration(), p.initiatedBy()));

        from.debit(p.amount());
        to.credit(p.amount());

        entries.save(LedgerEntry.of(transfer.getId(), from.getId(), LedgerDirection.DEBIT, p.amount(), from.getBalance()));
        entries.save(LedgerEntry.of(transfer.getId(), to.getId(), LedgerDirection.CREDIT, p.amount(), to.getBalance()));

        return transfer;
    }

    /** A paged statement for one account (newest first). Ownership is enforced by the caller. */
    @Transactional(readOnly = true)
    public Page<StatementLine> statement(Long accountId, Pageable pageable) {
        return entries.statement(accountId, pageable);
    }

    /** A member's transactions across the given accounts (newest first). Ownership enforced by the caller. */
    @Transactional(readOnly = true)
    public Page<MemberTransaction> memberTransactions(List<Long> accountIds, Pageable pageable) {
        if (accountIds.isEmpty()) {
            return Page.empty(pageable);
        }
        return entries.memberTransactions(accountIds, pageable);
    }

    /** The reconciliation invariant: total debits across the whole ledger equal total credits. */
    @Transactional(readOnly = true)
    public boolean isBalanced() {
        return entries.debitMinusCredit().signum() == 0;
    }

    /**
     * The trial balance, built from the journal: every GL account individually,
     * then member accounts aggregated by type, each netted into a single debit
     * or credit column. Across all rows the two columns sum equal, because the
     * journal keeps total debits equal to total credits.
     */
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<TrialBalanceRow> trialBalance() {
        List<TrialBalanceRow> rows = new ArrayList<>();
        for (GlTrialLine g : entries.glTrialBalance()) {
            rows.add(net(g.type() + " [" + g.accountNo() + "]", true, g.debit(), g.credit()));
        }
        for (MemberTrialLine m : entries.memberTrialBalance()) {
            rows.add(net(m.type() + " (members)", false, m.debit(), m.credit()));
        }
        return rows;
    }

    private static TrialBalanceRow net(String account, boolean generalLedger, BigDecimal debit, BigDecimal credit) {
        BigDecimal diff = debit.subtract(credit);
        BigDecimal netDebit = diff.signum() > 0 ? diff : BigDecimal.ZERO;
        BigDecimal netCredit = diff.signum() < 0 ? diff.negate() : BigDecimal.ZERO;
        return new TrialBalanceRow(account, generalLedger, netDebit, netCredit);
    }

    private Account lock(long id) {
        return accounts.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Account not found: " + id));
    }

    private static String newReference(TransferType type) {
        String prefix = switch (type) {
            case DEPOSIT -> "DEP";
            case WITHDRAWAL -> "WDR";
            case TRANSFER -> "TRF";
            case LOAN_DISBURSEMENT -> "DIS";
            case REPAYMENT -> "REP";
            case REVERSAL -> "REV";
        };
        String stamp = OffsetDateTime.now(ZoneOffset.UTC).format(STAMP);
        int suffix = RANDOM.nextInt(10_000);
        return "%s-%s-%04d".formatted(prefix, stamp, suffix);
    }
}
