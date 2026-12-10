package com.ajoring.api.loan;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    Optional<Loan> findByPublicId(UUID publicId);

    Page<Loan> findByMemberIdOrderByCreatedAtDesc(Long memberId, Pageable pageable);

    Page<Loan> findByStatusOrderByCreatedAtDesc(LoanStatus status, Pageable pageable);

    List<Loan> findAllByOrderByCreatedAtDesc();

    /** Loan count and outstanding balances grouped by status, for the portfolio report. */
    @Query("select new com.ajoring.api.loan.LoanStatusTotals("
            + "l.status, count(l), "
            + "coalesce(sum(l.outstandingPrincipal), 0), coalesce(sum(l.outstandingInterest), 0)) "
            + "from Loan l group by l.status order by l.status")
    List<LoanStatusTotals> totalsByStatus();

    /** Principal of every loan that reached disbursement (still active or closed). */
    @Query("select coalesce(sum(l.principal), 0) from Loan l "
            + "where l.status in (com.ajoring.api.loan.LoanStatus.DISBURSED, com.ajoring.api.loan.LoanStatus.CLOSED)")
    BigDecimal totalPrincipalDisbursed();

    /**
     * Loads a loan with a row lock, for state transitions that must not race
     * (disbursement, repayment). Serialises concurrent writes to the same loan.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Loan l where l.id = :id")
    Optional<Loan> findByIdForUpdate(@Param("id") Long id);

    /** Next loan-number serial; the 'LN' prefix and zero-padding are applied in code. */
    @Query(value = "SELECT nextval('loan_no_seq')", nativeQuery = true)
    long nextLoanNoSequence();
}
