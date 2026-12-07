package com.ajoring.api.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** One money movement. Exactly two ledger entries (a DEBIT and a CREDIT) reference it. */
@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransferType type;

    @Column(name = "from_account_id", nullable = false)
    private Long fromAccountId;

    @Column(name = "to_account_id", nullable = false)
    private Long toAccountId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransferStatus status;

    @Column(length = 255)
    private String narration;

    @Column(name = "initiated_by")
    private Long initiatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Transfer() {
        // for JPA
    }

    private Transfer(String reference, TransferType type, Long fromAccountId, Long toAccountId,
                     BigDecimal amount, String narration, Long initiatedBy) {
        this.reference = reference;
        this.type = type;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.status = TransferStatus.COMPLETED;
        this.narration = narration;
        this.initiatedBy = initiatedBy;
    }

    static Transfer completed(String reference, TransferType type, Long fromAccountId, Long toAccountId,
                              BigDecimal amount, String narration, Long initiatedBy) {
        return new Transfer(reference, type, fromAccountId, toAccountId, amount, narration, initiatedBy);
    }

    @PrePersist
    void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public TransferType getType() {
        return type;
    }

    public Long getFromAccountId() {
        return fromAccountId;
    }

    public Long getToAccountId() {
        return toAccountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public String getNarration() {
        return narration;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
