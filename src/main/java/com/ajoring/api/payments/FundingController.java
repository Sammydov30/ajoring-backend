package com.ajoring.api.payments;

import com.ajoring.api.payments.dto.FundingInitResponse;
import com.ajoring.api.payments.dto.FundingResponse;
import com.ajoring.api.payments.dto.InitFundingRequest;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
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

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments")
public class FundingController {

    private final FundingService fundingService;

    public FundingController(FundingService fundingService) {
        this.fundingService = fundingService;
    }

    @PostMapping("/fund")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Start funding one of your accounts via the active gateway (member). "
            + "Returns a checkout URL to send the member to.")
    public FundingInitResponse fund(@AuthenticationPrincipal AuthPrincipal caller,
                                    @Valid @RequestBody InitFundingRequest request) {
        return fundingService.initialize(caller, request);
    }

    @GetMapping
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "List the current member's funding attempts")
    public PageResponse<FundingResponse> myFunding(@AuthenticationPrincipal AuthPrincipal caller,
                                                   @PageableDefault(size = 20) Pageable pageable) {
        return fundingService.listMine(caller, pageable);
    }

    @PostMapping("/webhook/{gateway}")
    @Operation(summary = "Payment gateway webhook (public; authenticated by the provider's signature)")
    public Map<String, String> webhook(@PathVariable GatewayName gateway,
                                        @RequestBody(required = false) String rawBody,
                                        @RequestHeader Map<String, String> headers) {
        Map<String, String> lower = new LinkedHashMap<>();
        headers.forEach((k, v) -> lower.put(k.toLowerCase(), v));
        fundingService.handleWebhook(gateway, rawBody == null ? "" : rawBody, lower);
        return Map.of("status", "ok");
    }
}
