package com.ajoring.api.notification;

import com.ajoring.api.audit.AuditService;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.member.MemberRepository;
import com.ajoring.api.notification.dto.BroadcastResponse;
import com.ajoring.api.notification.dto.CreateBroadcastRequest;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Staff broadcasts: one message fanned out into every target user's in-app feed
 * and pushed to their devices (downtime notices, birthday wishes, public
 * events). The {@link Broadcast} row records what went out, to how many, and by
 * whom, for the staff history view.
 */
@Service
public class BroadcastService {

    private final BroadcastRepository broadcasts;
    private final UserNotificationRepository notifications;
    private final UserRepository users;
    private final MemberRepository members;
    private final PushService push;
    private final AuditService audit;

    public BroadcastService(BroadcastRepository broadcasts, UserNotificationRepository notifications,
                            UserRepository users, MemberRepository members, PushService push, AuditService audit) {
        this.broadcasts = broadcasts;
        this.notifications = notifications;
        this.users = users;
        this.members = members;
        this.push = push;
        this.audit = audit;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public BroadcastResponse send(AuthPrincipal caller, CreateBroadcastRequest request) {
        List<Long> targets = switch (request.audience()) {
            case ALL_USERS -> users.findAllUserIds();
            case ALL_MEMBERS -> members.findAllMemberUserIds();
        };

        List<UserNotification> batch = targets.stream()
                .map(uid -> UserNotification.of(uid, request.title(), request.body(), request.category()))
                .toList();
        notifications.saveAll(batch);

        Broadcast broadcast = broadcasts.save(Broadcast.of(request.title(), request.body(),
                request.category(), request.audience(), targets.size(), caller.userId()));

        push.sendToUsers(targets, request.title(), request.body());

        audit.record(caller.userId(), "BROADCAST_SEND", "broadcast", broadcast.getId(), null,
                Map.of("audience", request.audience().name(), "recipients", targets.size(),
                        "title", request.title()));
        return toResponse(broadcast);
    }

    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<BroadcastResponse> list(Pageable pageable) {
        return PageResponse.from(broadcasts.findAllByOrderByCreatedAtDesc(pageable)
                .map(BroadcastService::toResponse));
    }

    private static BroadcastResponse toResponse(Broadcast b) {
        return new BroadcastResponse(b.getId(), b.getTitle(), b.getBody(), b.getCategory(),
                b.getAudience(), b.getRecipientCount(), b.getCreatedAt());
    }
}
