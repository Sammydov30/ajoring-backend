package com.ajoring.api.loan;

import com.ajoring.api.loan.dto.LoanInstallmentResponse;
import com.ajoring.api.loan.dto.LoanResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class LoanMapper {

    public LoanResponse toResponse(Loan loan, List<LoanInstallment> schedule) {
        return new LoanResponse(
                loan.getId(),
                loan.getPublicId(),
                loan.getLoanNo(),
                loan.getMemberId(),
                loan.getAccountId(),
                loan.getPrincipal(),
                loan.getAnnualRatePercent(),
                loan.getTermMonths(),
                loan.getInterestMethod(),
                loan.getPurpose(),
                loan.getStatus(),
                loan.getTotalInterest(),
                loan.getOutstandingPrincipal(),
                loan.getOutstandingInterest(),
                loan.totalOutstanding(),
                loan.getRejectionReason(),
                loan.getDisbursedAt(),
                loan.getClosedAt(),
                loan.getCreatedAt(),
                schedule.stream().map(LoanMapper::toResponse).toList());
    }

    private static LoanInstallmentResponse toResponse(LoanInstallment i) {
        return new LoanInstallmentResponse(
                i.getInstallmentNo(),
                i.getDueDate(),
                i.getPrincipalDue(),
                i.getInterestDue(),
                i.getPrincipalPaid(),
                i.getInterestPaid(),
                i.getStatus());
    }
}
