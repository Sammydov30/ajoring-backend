package com.ajoring.api.notification;

import com.ajoring.api.notification.dto.BroadcastResponse;
import com.ajoring.api.notification.dto.CreateBroadcastRequest;
import com.ajoring.api.notification.dto.CreateScheduledBroadcastRequest;
import com.ajoring.api.notification.dto.ScheduledBroadcastResponse;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/broadcasts")
@Tag(name = "Broadcasts")
@SecurityRequirement(name = "bearerAuth")
public class BroadcastController {

    private final BroadcastService broadcasts;

    public BroadcastController(BroadcastService broadcasts) {
        this.broadcasts = broadcasts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a broadcast to an audience (admin). Fans out to the in-app feed and push.")
    public BroadcastResponse send(@AuthenticationPrincipal AuthPrincipal caller,
                                  @Valid @RequestBody CreateBroadcastRequest request) {
        return broadcasts.send(caller, request);
    }

    @GetMapping
    @Operation(summary = "History of sent broadcasts (admin/auditor)")
    public PageResponse<BroadcastResponse> list(@PageableDefault(size = 20) Pageable pageable) {
        return broadcasts.list(pageable);
    }

    @PostMapping("/scheduled")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Schedule a broadcast to auto-send once on a date or every year (admin)")
    public ScheduledBroadcastResponse createScheduled(@AuthenticationPrincipal AuthPrincipal caller,
                                                      @Valid @RequestBody CreateScheduledBroadcastRequest request) {
        return broadcasts.createScheduled(caller, request);
    }

    @GetMapping("/scheduled")
    @Operation(summary = "List scheduled/automatic broadcasts (admin/auditor)")
    public List<ScheduledBroadcastResponse> listScheduled() {
        return broadcasts.listScheduled();
    }

    @PostMapping("/scheduled/{id}/toggle")
    @Operation(summary = "Pause or resume a scheduled broadcast (admin)")
    public ScheduledBroadcastResponse toggleScheduled(@AuthenticationPrincipal AuthPrincipal caller,
                                                      @PathVariable Long id,
                                                      @RequestParam boolean active) {
        return broadcasts.toggleScheduled(caller, id, active);
    }

    @DeleteMapping("/scheduled/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a scheduled broadcast (admin)")
    public void deleteScheduled(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable Long id) {
        broadcasts.deleteScheduled(caller, id);
    }
}
