package com.ajoring.api.account;

import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A ledger account - either a member's (SAVINGS/SHARES/LOAN) or an internal GL
 * account. The entity owns its balance invariants: only {@code debit}/{@code credit}
 * change the balance, and only the ledger module calls them (the one rule that
 * keeps the books correct). A member account may never go negative.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @Column(name = "account_no", nullable = false, unique = true, length = 10)
    private String accountNo;

    @Column(name = "member_id")
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AccountType type;

    @Column(nullable = false, length = 3)
    private String currency = "NGN";

    @Column(nullable = false)
    private BigDecimal balance = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Account() {
        // for JPA
    }

    private Account(String accountNo, Long memberId, AccountType type) {
        this.accountNo = accountNo;
        this.memberId = memberId;
        this.type = type;
        this.currency = "NGN";
        this.balance = BigDecimal.ZERO;
        this.status = AccountStatus.ACTIVE;
    }

    /** Opens a new member account. GL accounts are seeded by migration, not here. */
    public static Account openForMember(String accountNo, Long memberId, AccountType type) {
        if (!type.isMemberAccount()) {
            throw new IllegalArgumentException("Not a member account type: " + type);
        }
        return new Account(accountNo, memberId, type);
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now();
        }
        if (this.publicId == null) {
            this.publicId = UUID.randomUUID();
        }
    }

    /**
     * Reduce the balance by {@code amount}. Rejected if a member account would go
     * negative; GL accounts may run negative by design.
     */
    public void debit(BigDecimal amount) {
        requirePostable(amount);
        BigDecimal next = this.balance.subtract(amount);
        if (type.isMemberAccount() && next.signum() < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds");
        }
        this.balance = next;
    }

    /** Increase the balance by {@code amount}. */
    public void credit(BigDecimal amount) {
        requirePostable(amount);
        this.balance = this.balance.add(amount);
    }

    private void requirePostable(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Amount must be positive");
        }
        if (status != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.CONFLICT, "Account " + accountNo + " is " + status);
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public Long getMemberId() {
        return memberId;
    }

    public AccountType getType() {
        return type;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
