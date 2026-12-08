package com.ajoring.api.loan.dto;

import com.ajoring.api.loan.InstallmentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record LoanInstallmentResponse(
        int installmentNo,
        LocalDate dueDate,
        BigDecimal principalDue,
        BigDecimal interestDue,
        BigDecimal principalPaid,
        BigDecimal interestPaid,
        InstallmentStatus status
) {
}
