package com.ajoring.api.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    Page<LedgerEntry> findByAccountIdOrderByCreatedAtDescIdDesc(Long accountId, Pageable pageable);

    /** A paged statement for one account: entries joined to their transfer context, newest first. */
    @Query("select new com.ajoring.api.ledger.StatementLine("
            + "e.id, t.reference, t.type, e.direction, e.amount, e.balanceAfter, t.narration, e.createdAt) "
            + "from LedgerEntry e join Transfer t on t.id = e.transferId "
            + "where e.accountId = :accountId order by e.createdAt desc, e.id desc")
    Page<StatementLine> statement(Long accountId, Pageable pageable);

    /** A member's transactions across several accounts, newest first, each line labelled with its account. */
    @Query("select new com.ajoring.api.ledger.MemberTransaction("
            + "a.accountNo, a.type, t.reference, t.type, e.direction, e.amount, e.balanceAfter, t.narration, e.createdAt) "
            + "from LedgerEntry e join Transfer t on t.id = e.transferId join Account a on a.id = e.accountId "
            + "where e.accountId in :accountIds order by e.createdAt desc, e.id desc")
    Page<MemberTransaction> memberTransactions(java.util.List<Long> accountIds, Pageable pageable);

    /**
     * The reconciliation invariant: across the whole ledger, total debits must
     * equal total credits. Returns the signed difference, which must be zero.
     */
    @Query("select coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.DEBIT "
            + "then e.amount else 0 end), 0) "
            + "- coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.CREDIT "
            + "then e.amount else 0 end), 0) from LedgerEntry e")
    BigDecimal debitMinusCredit();

    /**
     * Journal totals for each GL account, for the trial balance. Built from the
     * ledger entries (the authoritative journal), not stored balances.
     */
    @Query("select new com.ajoring.api.ledger.GlTrialLine(a.type, a.accountNo, "
            + "coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.DEBIT then e.amount else 0 end), 0), "
            + "coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.CREDIT then e.amount else 0 end), 0)) "
            + "from LedgerEntry e join Account a on a.id = e.accountId "
            + "where a.memberId is null group by a.type, a.accountNo order by a.type, a.accountNo")
    List<GlTrialLine> glTrialBalance();

    /** Journal totals for member accounts grouped by account type, for the trial balance. */
    @Query("select new com.ajoring.api.ledger.MemberTrialLine(a.type, "
            + "coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.DEBIT then e.amount else 0 end), 0), "
            + "coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.CREDIT then e.amount else 0 end), 0)) "
            + "from LedgerEntry e join Account a on a.id = e.accountId "
            + "where a.memberId is not null group by a.type order by a.type")
    List<MemberTrialLine> memberTrialBalance();
}
