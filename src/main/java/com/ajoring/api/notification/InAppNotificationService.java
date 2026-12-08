package com.ajoring.api.notification;

import com.ajoring.api.notification.dto.NotificationResponse;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/**
 * The in-app notification feed: the module API other features call to notify a
 * user ({@link #notify}), and the member-facing reads/writes for their own feed.
 * Creating a notification also fires a best-effort push to the user's devices.
 */
@Service
public class InAppNotificationService {

    private final UserNotificationRepository notifications;
    private final PushService push;

    public InAppNotificationService(UserNotificationRepository notifications, PushService push) {
        this.notifications = notifications;
        this.push = push;
    }

    /** Create a feed entry for a user and push it to their devices. Module API. */
    @Transactional
    public void notify(Long userId, String title, String body, NotificationCategory category) {
        notifications.save(UserNotification.of(userId, title, body, category));
        push.sendToUser(userId, title, body);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> listMine(AuthPrincipal caller, Pageable pageable) {
        return PageResponse.from(notifications
                .findByUserIdOrderByCreatedAtDesc(caller.userId(), pageable)
                .map(InAppNotificationService::toResponse));
    }

    @Transactional(readOnly = true)
    public long unreadCount(AuthPrincipal caller) {
        return notifications.countByUserIdAndReadAtIsNull(caller.userId());
    }

    @Transactional
    public NotificationResponse markRead(AuthPrincipal caller, Long id) {
        UserNotification n = notifications.findByIdAndUserId(id, caller.userId())
                .orElseThrow(() -> new NotFoundException("Notification not found"));
        n.markRead();
        return toResponse(n);
    }

    @Transactional
    public int markAllRead(AuthPrincipal caller) {
        return notifications.markAllRead(caller.userId(), OffsetDateTime.now());
    }

    private static NotificationResponse toResponse(UserNotification n) {
        return new NotificationResponse(n.getId(), n.getTitle(), n.getBody(), n.getCategory(),
                n.isRead(), n.getCreatedAt());
    }
}
