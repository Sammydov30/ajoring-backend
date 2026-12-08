package com.ajoring.api.loan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * One scheduled repayment. Carries what is due (split into principal and interest)
 * and what has been paid. The entity owns allocation: {@link #allocate} applies an
 * available amount interest-first, so the co-op recognises income before it retires
 * principal, and never records more paid than is due.
 */
@Entity
@Table(name = "loan_installments")
public class LoanInstallment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_id", nullable = false)
    private Long loanId;

    @Column(name = "installment_no", nullable = false)
    private int installmentNo;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "principal_due", nullable = false)
    private BigDecimal principalDue;

    @Column(name = "interest_due", nullable = false)
    private BigDecimal interestDue;

    @Column(name = "principal_paid", nullable = false)
    private BigDecimal principalPaid = BigDecimal.ZERO;

    @Column(name = "interest_paid", nullable = false)
    private BigDecimal interestPaid = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private InstallmentStatus status = InstallmentStatus.PENDING;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    protected LoanInstallment() {
        // for JPA
    }

    private LoanInstallment(Long loanId, int installmentNo, LocalDate dueDate,
                            BigDecimal principalDue, BigDecimal interestDue) {
        this.loanId = loanId;
        this.installmentNo = installmentNo;
        this.dueDate = dueDate;
        this.principalDue = principalDue;
        this.interestDue = interestDue;
    }

    static LoanInstallment of(Long loanId, int installmentNo, LocalDate dueDate,
                              BigDecimal principalDue, BigDecimal interestDue) {
        return new LoanInstallment(loanId, installmentNo, dueDate, principalDue, interestDue);
    }

    /** The split of a single payment: how much landed on interest and on principal. */
    record Allocation(BigDecimal interest, BigDecimal principal) {
        BigDecimal total() {
            return interest.add(principal);
        }
    }

    /**
     * Apply up to {@code available} to this installment, interest first then
     * principal, capped at what remains due. Returns the amounts actually applied.
     */
    Allocation allocate(BigDecimal available) {
        BigDecimal toInterest = min(available, interestOutstanding());
        BigDecimal left = available.subtract(toInterest);
        BigDecimal toPrincipal = min(left, principalOutstanding());

        this.interestPaid = this.interestPaid.add(toInterest);
        this.principalPaid = this.principalPaid.add(toPrincipal);
        refreshStatus();
        return new Allocation(toInterest, toPrincipal);
    }

    boolean isSettled() {
        return status == InstallmentStatus.PAID;
    }

    BigDecimal interestOutstanding() {
        return interestDue.subtract(interestPaid);
    }

    BigDecimal principalOutstanding() {
        return principalDue.subtract(principalPaid);
    }

    private void refreshStatus() {
        boolean nothingPaid = interestPaid.signum() == 0 && principalPaid.signum() == 0;
        boolean fullyPaid = interestOutstanding().signum() == 0 && principalOutstanding().signum() == 0;
        if (fullyPaid) {
            this.status = InstallmentStatus.PAID;
            this.paidAt = OffsetDateTime.now();
        } else if (nothingPaid) {
            this.status = InstallmentStatus.PENDING;
        } else {
            this.status = InstallmentStatus.PARTIAL;
        }
    }

    private static BigDecimal min(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    public Long getId() {
        return id;
    }

    public Long getLoanId() {
        return loanId;
    }

    public int getInstallmentNo() {
        return installmentNo;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public BigDecimal getPrincipalDue() {
        return principalDue;
    }

    public BigDecimal getInterestDue() {
        return interestDue;
    }

    public BigDecimal getPrincipalPaid() {
        return principalPaid;
    }

    public BigDecimal getInterestPaid() {
        return interestPaid;
    }

    public InstallmentStatus getStatus() {
        return status;
    }

    public OffsetDateTime getPaidAt() {
        return paidAt;
    }
}
