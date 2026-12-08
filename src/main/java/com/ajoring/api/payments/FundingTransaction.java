package com.ajoring.api.payments;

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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * One account-funding attempt through a payment gateway, and its lifecycle. Our
 * own {@code reference} is sent to the gateway as its transaction reference, so
 * the confirming webhook carries it straight back to this row. The money is
 * credited to the member's account only through the ledger, exactly once, when
 * {@link #markSuccess} flips PENDING to SUCCESS.
 */
@Entity
@Table(name = "funding_transactions")
public class FundingTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GatewayName gateway;

    @Column(name = "gateway_reference", length = 100)
    private String gatewayReference;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FundingStatus status;

    @Column(name = "transfer_reference", length = 40)
    private String transferReference;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "initiated_by", nullable = false)
    private Long initiatedBy;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected FundingTransaction() {
        // for JPA
    }

    private FundingTransaction(String reference, GatewayName gateway, Long memberId, Long accountId,
                               BigDecimal amount, Long initiatedBy) {
        this.reference = reference;
        this.gateway = gateway;
        this.memberId = memberId;
        this.accountId = accountId;
        this.amount = amount;
        this.initiatedBy = initiatedBy;
        this.status = FundingStatus.PENDING;
    }

    /** Begin a funding attempt; it starts PENDING until the gateway confirms payment. */
    public static FundingTransaction initiate(String reference, GatewayName gateway, Long memberId,
                                              Long accountId, BigDecimal amount, Long initiatedBy) {
        return new FundingTransaction(reference, gateway, memberId, accountId, amount, initiatedBy);
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public void recordGatewayReference(String gatewayReference) {
        this.gatewayReference = gatewayReference;
    }

    /**
     * Mark the funding paid and credited. The caller posts the ledger credit and
     * passes its reference. Only a PENDING row can be settled, so a replayed
     * webhook (the row already SUCCESS) is a no-op for the caller to detect via
     * {@link #isPending()} before crediting.
     */
    public void markSuccess(String transferReference) {
        requirePending();
        this.status = FundingStatus.SUCCESS;
        this.transferReference = transferReference;
        this.paidAt = OffsetDateTime.now();
    }

    public void markFailed() {
        if (this.status == FundingStatus.PENDING) {
            this.status = FundingStatus.FAILED;
        }
    }

    private void requirePending() {
        if (this.status != FundingStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT, "Funding is not pending (it is " + this.status + ")");
        }
    }

    public boolean isPending() {
        return this.status == FundingStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public GatewayName getGateway() {
        return gateway;
    }

    public String getGatewayReference() {
        return gatewayReference;
    }

    public Long getMemberId() {
        return memberId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public FundingStatus getStatus() {
        return status;
    }

    public String getTransferReference() {
        return transferReference;
    }

    public Long getInitiatedBy() {
        return initiatedBy;
    }

    public OffsetDateTime getPaidAt() {
        return paidAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
