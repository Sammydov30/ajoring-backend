package com.ajoring.api.withdrawal;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface WithdrawalRequestRepository extends JpaRepository<WithdrawalRequest, Long> {

    Page<WithdrawalRequest> findByMemberIdOrderByCreatedAtDesc(Long memberId, Pageable pageable);

    Page<WithdrawalRequest> findByStatusOrderByCreatedAtDesc(WithdrawalStatus status, Pageable pageable);

    Page<WithdrawalRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /**
     * Money already spoken for by this account's still-pending requests. Used to
     * compute the available balance, so a member cannot queue requests that
     * together exceed what they hold.
     */
    @Query("select coalesce(sum(w.amount), 0) from WithdrawalRequest w "
            + "where w.accountId = :accountId and w.status = com.ajoring.api.withdrawal.WithdrawalStatus.PENDING")
    BigDecimal pendingTotalForAccount(@Param("accountId") Long accountId);

    /**
     * Loads a request with a row lock, for the decision transitions that must not
     * race (approve/reject/cancel). Serialises concurrent writes to the same row.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WithdrawalRequest w where w.id = :id")
    Optional<WithdrawalRequest> findByIdForUpdate(@Param("id") Long id);

    /** Next withdrawal-number serial; the 'WR' prefix and zero-padding are applied in code. */
    @Query(value = "SELECT nextval('withdrawal_no_seq')", nativeQuery = true)
    long nextRequestNoSequence();
}
