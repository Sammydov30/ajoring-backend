package com.ajoring.api.withdrawal;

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
 * A member's request to withdraw money, and its lifecycle. The cash only ever
 * moves through the ledger (as a WITHDRAWAL transfer); this aggregate owns the
 * <em>state machine</em>. Every transition is a method here, so illegal moves
 * (approving a cancelled request, deciding twice) cannot be expressed. The
 * maker-checker rule lives in {@link #approve}: the staff member who settles a
 * queued request must not be the one who raised it.
 */
@Entity
@Table(name = "withdrawal_requests")
public class WithdrawalRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_no", nullable = false, unique = true, length = 20)
    private String requestNo;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(length = 255)
    private String narration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WithdrawalStatus status;

    @Column(name = "auto_approved", nullable = false)
    private boolean autoApproved = false;

    @Column(name = "transfer_reference", length = 40)
    private String transferReference;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected WithdrawalRequest() {
        // for JPA
    }

    private WithdrawalRequest(String requestNo, Long memberId, Long accountId, BigDecimal amount,
                              String narration, Long requestedBy) {
        this.requestNo = requestNo;
        this.memberId = memberId;
        this.accountId = accountId;
        this.amount = amount;
        this.narration = narration;
        this.requestedBy = requestedBy;
        this.status = WithdrawalStatus.PENDING;
    }

    /** A member raises a new withdrawal request. It starts PENDING; no money has moved yet. */
    public static WithdrawalRequest request(String requestNo, Long memberId, Long accountId,
                                            BigDecimal amount, String narration, Long requestedBy) {
        return new WithdrawalRequest(requestNo, memberId, accountId, amount, narration, requestedBy);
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

    /**
     * Settle without a human checker - the request routed straight through
     * (approval disabled) or fell at or under the auto-approve limit. The caller
     * posts the matching ledger transfer and passes its reference.
     */
    public void settleAutomatically(String reference) {
        requirePending();
        this.status = WithdrawalStatus.APPROVED;
        this.autoApproved = true;
        this.transferReference = reference;
        this.decidedAt = OffsetDateTime.now();
    }

    /**
     * Staff approves a queued request. Maker-checker: the approver cannot be the
     * member who raised it. The caller posts the ledger transfer and passes its
     * reference.
     */
    public void approve(Long staffUserId, String reference) {
        requirePending();
        requireDifferentActor(staffUserId, "You cannot approve your own withdrawal request");
        this.status = WithdrawalStatus.APPROVED;
        this.decidedBy = staffUserId;
        this.transferReference = reference;
        this.decidedAt = OffsetDateTime.now();
    }

    /** Staff declines a queued request, recording a reason shown to the member. */
    public void reject(Long staffUserId, String reason) {
        requirePending();
        this.status = WithdrawalStatus.REJECTED;
        this.decidedBy = staffUserId;
        this.rejectionReason = reason;
        this.decidedAt = OffsetDateTime.now();
    }

    /** The member withdraws a request that has not yet been decided. */
    public void cancel() {
        requirePending();
        this.status = WithdrawalStatus.CANCELLED;
        this.decidedAt = OffsetDateTime.now();
    }

    private void requirePending() {
        if (this.status != WithdrawalStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "Only a pending request can change (it is " + this.status + ")");
        }
    }

    private void requireDifferentActor(Long actorUserId, String message) {
        if (this.requestedBy.equals(actorUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, message);
        }
    }

    public Long getId() {
        return id;
    }

    public String getRequestNo() {
        return requestNo;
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

    public String getNarration() {
        return narration;
    }

    public WithdrawalStatus getStatus() {
        return status;
    }

    public boolean isAutoApproved() {
        return autoApproved;
    }

    public String getTransferReference() {
        return transferReference;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Long getRequestedBy() {
        return requestedBy;
    }

    public Long getDecidedBy() {
        return decidedBy;
    }

    public OffsetDateTime getDecidedAt() {
        return decidedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
