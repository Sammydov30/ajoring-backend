package com.ajoring.api.account;

import com.ajoring.api.account.dto.AccountResponse;
import com.ajoring.api.account.dto.StatementLineResponse;
import com.ajoring.api.ledger.StatementLine;
import org.springframework.stereotype.Component;

@Component
public class AccountMapper {

    public AccountResponse toResponse(Account a) {
        return new AccountResponse(
                a.getId(),
                a.getPublicId(),
                a.getAccountNo(),
                a.getType(),
                a.getCurrency(),
                a.getBalance(),
                a.getStatus(),
                a.getCreatedAt());
    }

    public StatementLineResponse toResponse(StatementLine line) {
        return new StatementLineResponse(
                line.reference(),
                line.type(),
                line.direction(),
                line.amount(),
                line.balanceAfter(),
                line.narration(),
                line.postedAt());
    }
}
