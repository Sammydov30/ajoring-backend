package com.ajoring.api.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByPublicId(UUID publicId);

    /**
     * Loads an account with a row lock, for balance changes. The ledger locks
     * accounts in a consistent id order to avoid deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    List<Account> findByMemberIdOrderByCreatedAtAsc(Long memberId);

    /** Summed balance of member accounts grouped by type, for the member-portfolio report. */
    @Query("select new com.ajoring.api.account.AccountTypeTotal(a.type, coalesce(sum(a.balance), 0)) "
            + "from Account a where a.memberId is not null group by a.type order by a.type")
    List<AccountTypeTotal> memberBalanceTotals();

    boolean existsByMemberIdAndType(Long memberId, AccountType type);

    Optional<Account> findByType(AccountType type);

    Optional<Account> findByAccountNo(String accountNo);

    Optional<Account> findFirstByMemberIdAndTypeOrderByCreatedAtAsc(Long memberId, AccountType type);

    /** Next 9-digit account serial; the NUBAN check digit is appended in code. */
    @Query(value = "SELECT nextval('account_serial_seq')", nativeQuery = true)
    long nextAccountSerial();
}
