package com.ajoring.api.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    Page<LedgerEntry> findByAccountIdOrderByCreatedAtDescIdDesc(Long accountId, Pageable pageable);

    /** A paged statement for one account: entries joined to their transfer context, newest first. */
    @Query("select new com.ajoring.api.ledger.StatementLine("
            + "e.id, t.reference, t.type, e.direction, e.amount, e.balanceAfter, t.narration, e.createdAt) "
            + "from LedgerEntry e join Transfer t on t.id = e.transferId "
            + "where e.accountId = :accountId order by e.createdAt desc, e.id desc")
    Page<StatementLine> statement(Long accountId, Pageable pageable);

    /**
     * The reconciliation invariant: across the whole ledger, total debits must
     * equal total credits. Returns the signed difference, which must be zero.
     */
    @Query("select coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.DEBIT "
            + "then e.amount else 0 end), 0) "
            + "- coalesce(sum(case when e.direction = com.ajoring.api.ledger.LedgerDirection.CREDIT "
            + "then e.amount else 0 end), 0) from LedgerEntry e")
    BigDecimal debitMinusCredit();
}
