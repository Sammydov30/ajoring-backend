package com.ajoring.api.loan;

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
import java.util.UUID;

/**
 * A loan and its lifecycle. The money itself only ever moves through the ledger;
 * this aggregate owns the <em>state machine</em> and the authoritative amounts
 * owed (outstanding principal and interest). Every transition is a method here, so
 * illegal moves (approving a disbursed loan, a member approving their own loan) are
 * impossible to express - the maker-checker rule lives in {@link #approve} and
 * {@link #disburse}.
 */
@Entity
@Table(name = "loans")
public class Loan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @Column(name = "loan_no", nullable = false, unique = true, length = 20)
    private String loanNo;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "account_id")
    private Long accountId;

    @Column(nullable = false)
    private BigDecimal principal;

    @Column(name = "annual_rate_percent", nullable = false)
    private BigDecimal annualRatePercent;

    @Column(name = "term_months", nullable = false)
    private int termMonths;

    @Enumerated(EnumType.STRING)
    @Column(name = "interest_method", nullable = false, length = 20)
    private InterestMethod interestMethod;

    @Column(length = 255)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanStatus status;

    @Column(name = "total_interest", nullable = false)
    private BigDecimal totalInterest = BigDecimal.ZERO;

    @Column(name = "outstanding_principal", nullable = false)
    private BigDecimal outstandingPrincipal = BigDecimal.ZERO;

    @Column(name = "outstanding_interest", nullable = false)
    private BigDecimal outstandingInterest = BigDecimal.ZERO;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "applied_by", nullable = false)
    private Long appliedBy;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "disbursed_by")
    private Long disbursedBy;

    @Column(name = "disbursed_at")
    private OffsetDateTime disbursedAt;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Loan() {
        // for JPA
    }

    private Loan(String loanNo, Long memberId, BigDecimal principal, BigDecimal annualRatePercent,
                 int termMonths, InterestMethod interestMethod, String purpose, Long appliedBy) {
        this.loanNo = loanNo;
        this.memberId = memberId;
        this.principal = principal;
        this.annualRatePercent = annualRatePercent;
        this.termMonths = termMonths;
        this.interestMethod = interestMethod;
        this.purpose = purpose;
        this.appliedBy = appliedBy;
        this.status = LoanStatus.APPLIED;
    }

    /** A member applies for a loan. Terms (rate, method) are set by policy, not the applicant. */
    public static Loan apply(String loanNo, Long memberId, BigDecimal principal, BigDecimal annualRatePercent,
                             int termMonths, InterestMethod interestMethod, String purpose, Long appliedBy) {
        return new Loan(loanNo, memberId, principal, annualRatePercent, termMonths, interestMethod, purpose, appliedBy);
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        this.updatedAt = now;
        if (this.publicId == null) this.publicId = UUID.randomUUID();
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    /** Staff approves the application. Maker-checker: the approver cannot be the applicant. */
    public void approve(Long staffUserId) {
        requireStatus(LoanStatus.APPLIED, "Only an applied loan can be approved");
        requireDifferentActor(staffUserId, "You cannot approve your own loan application");
        this.status = LoanStatus.APPROVED;
        this.approvedBy = staffUserId;
    }

    /** Staff rejects the application, recording a reason. */
    public void reject(Long staffUserId, String reason) {
        requireStatus(LoanStatus.APPLIED, "Only an applied loan can be rejected");
        this.status = LoanStatus.REJECTED;
        this.approvedBy = staffUserId;
        this.rejectionReason = reason;
    }

    /** The member withdraws an application that has not yet been decided. */
    public void cancel() {
        requireStatus(LoanStatus.APPLIED, "Only an applied loan can be cancelled");
        this.status = LoanStatus.CANCELLED;
    }

    /**
     * Mark an approved loan disbursed, binding its LOAN account and opening the
     * balances owed. Maker-checker: the person disbursing cannot be the applicant.
     * The caller is responsible for the ledger postings and schedule.
     */
    public void disburse(Long staffUserId, Long loanAccountId, BigDecimal totalInterest) {
        requireStatus(LoanStatus.APPROVED, "Only an approved loan can be disbursed");
        requireDifferentActor(staffUserId, "You cannot disburse your own loan");
        this.status = LoanStatus.DISBURSED;
        this.disbursedBy = staffUserId;
        this.accountId = loanAccountId;
        this.disbursedAt = OffsetDateTime.now();
        this.totalInterest = totalInterest;
        this.outstandingPrincipal = this.principal;
        this.outstandingInterest = totalInterest;
    }

    /**
     * Record a repayment against the running balances. Closes the loan once both
     * principal and interest are fully settled.
     */
    public void applyRepayment(BigDecimal interestPaid, BigDecimal principalPaid) {
        requireStatus(LoanStatus.DISBURSED, "Only a disbursed loan can be repaid");
        this.outstandingInterest = this.outstandingInterest.subtract(interestPaid);
        this.outstandingPrincipal = this.outstandingPrincipal.subtract(principalPaid);
        if (this.outstandingInterest.signum() < 0 || this.outstandingPrincipal.signum() < 0) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE, "Repayment exceeds the amount outstanding");
        }
        if (this.outstandingInterest.signum() == 0 && this.outstandingPrincipal.signum() == 0) {
            this.status = LoanStatus.CLOSED;
            this.closedAt = OffsetDateTime.now();
        }
    }

    /** Total still owed, principal plus interest. */
    public BigDecimal totalOutstanding() {
        return outstandingPrincipal.add(outstandingInterest);
    }

    public boolean isActive() {
        return status == LoanStatus.DISBURSED;
    }

    private void requireStatus(LoanStatus expected, String message) {
        if (this.status != expected) {
            throw new BusinessException(ErrorCode.CONFLICT, message + " (loan is " + this.status + ")");
        }
    }

    private void requireDifferentActor(Long actorUserId, String message) {
        if (this.appliedBy.equals(actorUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, message);
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public String getLoanNo() {
        return loanNo;
    }

    public Long getMemberId() {
        return memberId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public BigDecimal getPrincipal() {
        return principal;
    }

    public BigDecimal getAnnualRatePercent() {
        return annualRatePercent;
    }

    public int getTermMonths() {
        return termMonths;
    }

    public InterestMethod getInterestMethod() {
        return interestMethod;
    }

    public String getPurpose() {
        return purpose;
    }

    public LoanStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalInterest() {
        return totalInterest;
    }

    public BigDecimal getOutstandingPrincipal() {
        return outstandingPrincipal;
    }

    public BigDecimal getOutstandingInterest() {
        return outstandingInterest;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Long getAppliedBy() {
        return appliedBy;
    }

    public Long getApprovedBy() {
        return approvedBy;
    }

    public Long getDisbursedBy() {
        return disbursedBy;
    }

    public OffsetDateTime getDisbursedAt() {
        return disbursedAt;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
