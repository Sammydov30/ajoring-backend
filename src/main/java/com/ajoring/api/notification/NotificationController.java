package com.ajoring.api.notification;

import com.ajoring.api.notification.dto.NotificationResponse;
import com.ajoring.api.notification.dto.RegisterPushTokenRequest;
import com.ajoring.api.notification.dto.UnreadCountResponse;
import com.ajoring.api.notification.dto.WebPushConfigResponse;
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

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final InAppNotificationService notifications;
    private final PushService push;
    private final PushProperties pushProperties;

    public NotificationController(InAppNotificationService notifications, PushService push,
                                  PushProperties pushProperties) {
        this.notifications = notifications;
        this.push = push;
        this.pushProperties = pushProperties;
    }

    @GetMapping
    @Operation(summary = "The current user's in-app notification feed, newest first")
    public PageResponse<NotificationResponse> list(@AuthenticationPrincipal AuthPrincipal caller,
                                                   @PageableDefault(size = 20) Pageable pageable) {
        return notifications.listMine(caller, pageable);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "How many unread notifications the current user has (for the bell badge)")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal AuthPrincipal caller) {
        return new UnreadCountResponse(notifications.unreadCount(caller));
    }

    @PostMapping("/{id}/read")
    @Operation(summary = "Mark one notification read")
    public NotificationResponse read(@AuthenticationPrincipal AuthPrincipal caller, @PathVariable Long id) {
        return notifications.markRead(caller, id);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark all of the current user's notifications read")
    public void readAll(@AuthenticationPrincipal AuthPrincipal caller) {
        notifications.markAllRead(caller);
    }

    @PostMapping("/push-tokens")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Register this device's push token for the current user")
    public void registerPushToken(@AuthenticationPrincipal AuthPrincipal caller,
                                  @Valid @RequestBody RegisterPushTokenRequest request) {
        push.register(caller.userId(), request.platform(), request.token());
    }

    @DeleteMapping("/push-tokens")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Unregister a push token (e.g. on sign-out)")
    public void unregisterPushToken(@RequestParam String token) {
        push.unregister(token);
    }

    @GetMapping("/push/config")
    @Operation(summary = "Web Push (VAPID) config for the browser: whether it is enabled and the public key")
    public WebPushConfigResponse pushConfig() {
        PushProperties.Web web = pushProperties.web();
        boolean enabled = web.configured();
        return new WebPushConfigResponse(enabled, enabled ? web.publicKey() : null);
    }
}
