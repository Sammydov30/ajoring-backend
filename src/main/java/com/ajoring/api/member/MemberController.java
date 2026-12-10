package com.ajoring.api.member;

import com.ajoring.api.member.dto.CreateMemberRequest;
import com.ajoring.api.member.dto.MemberResponse;
import com.ajoring.api.member.dto.RejectKycRequest;
import com.ajoring.api.member.dto.UpdateMemberRequest;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/members")
@Tag(name = "Members")
@SecurityRequirement(name = "bearerAuth")
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create my member profile")
    public MemberResponse createMyProfile(@AuthenticationPrincipal AuthPrincipal caller,
                                          @Valid @RequestBody CreateMemberRequest request) {
        return memberService.createMyProfile(caller, request);
    }

    @GetMapping("/me")
    @Operation(summary = "Get my member profile")
    public MemberResponse getMyProfile(@AuthenticationPrincipal AuthPrincipal caller) {
        return memberService.getMyProfile(caller);
    }

    @PatchMapping("/me")
    @Operation(summary = "Update my member profile (while KYC is pending)")
    public MemberResponse updateMyProfile(@AuthenticationPrincipal AuthPrincipal caller,
                                          @Valid @RequestBody UpdateMemberRequest request) {
        return memberService.updateMyProfile(caller, request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a member by public id (owner or staff)")
    public MemberResponse getMember(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return memberService.getMember(caller, id);
    }

    @GetMapping
    @Operation(summary = "List members (staff only)")
    public PageResponse<MemberResponse> listMembers(
            @RequestParam(required = false) KycStatus status,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return memberService.listMembers(status, pageable);
    }

    @PostMapping("/{id}/approval")
    @Operation(summary = "Approve a member's KYC (ADMIN; maker-checker)")
    public MemberResponse approve(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable UUID id) {
        return memberService.approve(caller, id);
    }

    @PostMapping("/{id}/rejection")
    @Operation(summary = "Reject a member's KYC (ADMIN; maker-checker)")
    public MemberResponse reject(@AuthenticationPrincipal AuthPrincipal caller,
                                 @PathVariable UUID id,
                                 @Valid @RequestBody RejectKycRequest request) {
        return memberService.reject(caller, id, request.reason());
    }
}
