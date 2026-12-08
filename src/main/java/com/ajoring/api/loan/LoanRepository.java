package com.ajoring.api.loan;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    Page<Loan> findByMemberIdOrderByCreatedAtDesc(Long memberId, Pageable pageable);

    Page<Loan> findByStatusOrderByCreatedAtDesc(LoanStatus status, Pageable pageable);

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
