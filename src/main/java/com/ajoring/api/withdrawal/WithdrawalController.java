package com.ajoring.api.withdrawal;

import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import com.ajoring.api.withdrawal.dto.CreateWithdrawalRequest;
import com.ajoring.api.withdrawal.dto.RejectWithdrawalRequest;
import com.ajoring.api.withdrawal.dto.WithdrawalResponse;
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
@RequestMapping("/api/v1/withdrawals")
@Tag(name = "Withdrawals")
@SecurityRequirement(name = "bearerAuth")
public class WithdrawalController {

    private final WithdrawalService withdrawalService;

    public WithdrawalController(WithdrawalService withdrawalService) {
        this.withdrawalService = withdrawalService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Request a withdrawal from one of your accounts (member). Settles straight "
            + "through, auto-approves, or queues for staff depending on the admin settings. "
            + "Send an Idempotency-Key header to make a retry safe.")
    public WithdrawalResponse request(@AuthenticationPrincipal AuthPrincipal caller,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                      @Valid @RequestBody CreateWithdrawalRequest request) {
        return withdrawalService.request(caller, request, idempotencyKey);
    }

    @GetMapping
    @Operation(summary = "List the current member's withdrawal requests")
    public PageResponse<WithdrawalResponse> myWithdrawals(@AuthenticationPrincipal AuthPrincipal caller,
                                                          @PageableDefault(size = 20) Pageable pageable) {
        return withdrawalService.listMyWithdrawals(caller, pageable);
    }

    @GetMapping("/all")
    @Operation(summary = "List all withdrawal requests, optionally filtered by status (staff)")
    public PageResponse<WithdrawalResponse> all(@RequestParam(required = false) WithdrawalStatus status,
                                                @PageableDefault(size = 20) Pageable pageable) {
        return withdrawalService.listAll(status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a withdrawal request (owner or staff)")
    public WithdrawalResponse get(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable Long id) {
        return withdrawalService.get(caller, id);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve and settle a pending withdrawal (teller/admin; never the requester). "
            + "Send an Idempotency-Key header to make a retry safe.")
    public WithdrawalResponse approve(@AuthenticationPrincipal AuthPrincipal caller,
                                      @PathVariable Long id,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return withdrawalService.approve(caller, id, idempotencyKey);
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a pending withdrawal with a reason (teller/admin)")
    public WithdrawalResponse reject(@AuthenticationPrincipal AuthPrincipal caller,
                                     @PathVariable Long id,
                                     @Valid @RequestBody RejectWithdrawalRequest request) {
        return withdrawalService.reject(caller, id, request.reason());
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a pending withdrawal request (member)")
    public WithdrawalResponse cancel(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable Long id) {
        return withdrawalService.cancel(caller, id);
    }
}
