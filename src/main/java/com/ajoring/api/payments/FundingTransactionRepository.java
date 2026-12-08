package com.ajoring.api.payments;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FundingTransactionRepository extends JpaRepository<FundingTransaction, Long> {

    Page<FundingTransaction> findByMemberIdOrderByCreatedAtDesc(Long memberId, Pageable pageable);

    /**
     * Loads a funding row by our reference with a row lock, for the webhook that
     * settles it. Serialises concurrent webhook deliveries of the same payment,
     * so the ledger credit happens exactly once.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from FundingTransaction f where f.reference = :reference")
    Optional<FundingTransaction> findByReferenceForUpdate(@Param("reference") String reference);
}
