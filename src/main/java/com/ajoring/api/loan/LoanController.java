package com.ajoring.api.loan;

import com.ajoring.api.loan.dto.ApplyLoanRequest;
import com.ajoring.api.loan.dto.LoanResponse;
import com.ajoring.api.loan.dto.RejectLoanRequest;
import com.ajoring.api.loan.dto.RepayLoanRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/loans")
@Tag(name = "Loans")
@SecurityRequirement(name = "bearerAuth")
public class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Apply for a loan (member). Rate and method are set by policy.")
    public LoanResponse apply(@AuthenticationPrincipal AuthPrincipal caller,
                              @Valid @RequestBody ApplyLoanRequest request) {
        return loanService.apply(caller, request);
    }

    @GetMapping
    @Operation(summary = "List the current member's loans")
    public PageResponse<LoanResponse> myLoans(@AuthenticationPrincipal AuthPrincipal caller,
                                              @PageableDefault(size = 20) Pageable pageable) {
        return loanService.listMyLoans(caller, pageable);
    }

    @GetMapping("/all")
    @Operation(summary = "List all loans, optionally filtered by status (staff)")
    public PageResponse<LoanResponse> all(@RequestParam(required = false) LoanStatus status,
                                          @PageableDefault(size = 20) Pageable pageable) {
        return loanService.listLoans(status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a loan and its repayment schedule (owner or staff)")
    public LoanResponse get(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return loanService.getLoan(caller, id);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a loan application (loan officer/admin; never the applicant)")
    public LoanResponse approve(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return loanService.approve(caller, id);
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a loan application with a reason (loan officer/admin)")
    public LoanResponse reject(@AuthenticationPrincipal AuthPrincipal caller,
                               @PathVariable UUID id,
                               @Valid @RequestBody RejectLoanRequest request) {
        return loanService.reject(caller, id, request.reason());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Withdraw a loan application that has not been decided (member)")
    public LoanResponse cancel(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return loanService.cancel(caller, id);
    }

    @PostMapping("/{id}/disburse")
    @Operation(summary = "Disburse an approved loan to the member's savings (teller/admin). "
            + "Send an Idempotency-Key header to make a retry safe.")
    public LoanResponse disburse(@AuthenticationPrincipal AuthPrincipal caller,
                                 @PathVariable UUID id,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return loanService.disburse(caller, id, idempotencyKey);
    }

    @PostMapping("/{id}/repay")
    @Operation(summary = "Repay a loan from the member's savings (owner or staff). "
            + "Send an Idempotency-Key header to make a retry safe.")
    public LoanResponse repay(@AuthenticationPrincipal AuthPrincipal caller,
                              @PathVariable UUID id,
                              @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                              @Valid @RequestBody RepayLoanRequest request) {
        return loanService.repay(caller, id, request, idempotencyKey);
    }
}
