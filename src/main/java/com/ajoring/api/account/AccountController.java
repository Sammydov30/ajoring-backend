package com.ajoring.api.account;

import com.ajoring.api.account.dto.AccountResponse;
import com.ajoring.api.account.dto.MoneyRequest;
import com.ajoring.api.account.dto.OpenAccountRequest;
import com.ajoring.api.account.dto.StatementLineResponse;
import com.ajoring.api.account.dto.TransactionReceipt;
import com.ajoring.api.account.dto.TransferRequest;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
@SecurityRequirement(name = "bearerAuth")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a new account (SAVINGS or SHARES) for the current member")
    public AccountResponse open(@AuthenticationPrincipal AuthPrincipal caller,
                                @Valid @RequestBody OpenAccountRequest request) {
        return accountService.openMyAccount(caller, request.type());
    }

    @GetMapping
    @Operation(summary = "List the current member's accounts")
    public PageResponse<AccountResponse> list(@AuthenticationPrincipal AuthPrincipal caller) {
        return accountService.listMyAccounts(caller);
    }

    @GetMapping("/member/{memberId}")
    @Operation(summary = "List a member's accounts (staff)")
    public PageResponse<AccountResponse> memberAccounts(@PathVariable UUID memberId) {
        return accountService.listMemberAccounts(memberId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an account (owner or staff)")
    public AccountResponse get(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return accountService.getAccount(caller, id);
    }

    @GetMapping("/transactions")
    @Operation(summary = "The current member's transactions across all their accounts, newest first")
    public PageResponse<com.ajoring.api.account.dto.TransactionLineResponse> myTransactions(
            @AuthenticationPrincipal AuthPrincipal caller,
            @PageableDefault(size = 20) Pageable pageable) {
        return accountService.myTransactions(caller, pageable);
    }

    @GetMapping("/{id}/statement")
    @Operation(summary = "Paged statement of an account's ledger entries (owner or staff)")
    public PageResponse<StatementLineResponse> statement(
            @AuthenticationPrincipal AuthPrincipal caller,
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable) {
        return accountService.statement(caller, id, pageable);
    }

    @PostMapping("/{id}/deposit")
    @Operation(summary = "Deposit cash into a member account (teller/admin)")
    public TransactionReceipt deposit(@AuthenticationPrincipal AuthPrincipal caller,
                                      @PathVariable UUID id,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                      @Valid @RequestBody MoneyRequest request) {
        return accountService.deposit(caller, id, request, idempotencyKey);
    }

    @PostMapping("/{id}/withdrawal")
    @Operation(summary = "Withdraw cash from a member account (teller/admin)")
    public TransactionReceipt withdraw(@AuthenticationPrincipal AuthPrincipal caller,
                                       @PathVariable UUID id,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                       @Valid @RequestBody MoneyRequest request) {
        return accountService.withdraw(caller, id, request, idempotencyKey);
    }

    @PostMapping("/{id}/transfer")
    @Operation(summary = "Transfer money from the caller's account to another member's account (by NUBAN). "
            + "Send an Idempotency-Key header to make a retry safe.")
    public TransactionReceipt transfer(@AuthenticationPrincipal AuthPrincipal caller,
                                       @PathVariable UUID id,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                       @Valid @RequestBody TransferRequest request) {
        return accountService.transfer(caller, id, request, idempotencyKey);
    }
}
