package com.ajoring.api.withdrawal;

import com.ajoring.api.withdrawal.dto.WithdrawalResponse;
import org.springframework.stereotype.Component;

@Component
public class WithdrawalMapper {

    public WithdrawalResponse toResponse(WithdrawalRequest w, String accountNo) {
        return new WithdrawalResponse(
                w.getId(),
                w.getRequestNo(),
                w.getMemberId(),
                w.getAccountId(),
                accountNo,
                w.getAmount(),
                w.getNarration(),
                w.getStatus(),
                w.isAutoApproved(),
                w.getTransferReference(),
                w.getRejectionReason(),
                w.getDecidedBy(),
                w.getDecidedAt(),
                w.getCreatedAt());
    }
}
