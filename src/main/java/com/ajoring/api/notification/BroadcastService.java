package com.ajoring.api.notification;

import com.ajoring.api.audit.AuditService;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.member.Member;
import com.ajoring.api.member.MemberRepository;
import com.ajoring.api.notification.dto.BroadcastResponse;
import com.ajoring.api.notification.dto.CreateBroadcastRequest;
import com.ajoring.api.notification.dto.CreateScheduledBroadcastRequest;
import com.ajoring.api.notification.dto.ScheduledBroadcastResponse;
import com.ajoring.api.settings.SettingKey;
import com.ajoring.api.settings.SettingsService;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.web.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Staff broadcasts: one message fanned out into every target user's in-app feed
 * and pushed to their devices (downtime notices, birthday wishes, public
 * events). The {@link Broadcast} row records what went out, to how many, and by
 * whom, for the staff history view.
 *
 * <p>Broadcasts can also be scheduled: a one-off on a date, or an annual event
 * (public holidays, anniversaries), each toggleable. A once-daily job fires the
 * ones that are due ({@link #runScheduled(LocalDate)}) and sends automatic
 * birthday greetings ({@link #runBirthdays(LocalDate)}) when that is enabled in
 * settings. Manual {@link #send} still works as before.
 */
@Service
public class BroadcastService {

    private static final Logger log = LoggerFactory.getLogger(BroadcastService.class);

    private final BroadcastRepository broadcasts;
    private final ScheduledBroadcastRepository scheduled;
    private final UserNotificationRepository notifications;
    private final InAppNotificationService inApp;
    private final UserRepository users;
    private final MemberRepository members;
    private final PushService push;
    private final SettingsService settings;
    private final AuditService audit;

    public BroadcastService(BroadcastRepository broadcasts, ScheduledBroadcastRepository scheduled,
                            UserNotificationRepository notifications, InAppNotificationService inApp,
                            UserRepository users, MemberRepository members, PushService push,
                            SettingsService settings, AuditService audit) {
        this.broadcasts = broadcasts;
        this.scheduled = scheduled;
        this.notifications = notifications;
        this.inApp = inApp;
        this.users = users;
        this.members = members;
        this.push = push;
        this.settings = settings;
        this.audit = audit;
    }

    // --- manual send ---

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public BroadcastResponse send(AuthPrincipal caller, CreateBroadcastRequest request) {
        Broadcast broadcast = dispatch(request.title(), request.body(), request.category(),
                request.audience(), caller.userId());
        audit.record(caller.userId(), "BROADCAST_SEND", "broadcast", broadcast.getId(), null,
                Map.of("audience", request.audience().name(), "recipients", broadcast.getRecipientCount(),
                        "title", request.title()));
        return toResponse(broadcast);
    }

    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public PageResponse<BroadcastResponse> list(Pageable pageable) {
        return PageResponse.from(broadcasts.findAllByOrderByCreatedAtDesc(pageable)
                .map(BroadcastService::toResponse));
    }

    // --- scheduled broadcasts (admin CRUD) ---

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ScheduledBroadcastResponse createScheduled(AuthPrincipal caller, CreateScheduledBroadcastRequest request) {
        ScheduledBroadcast entity = switch (request.scheduleType()) {
            case ONCE -> {
                if (request.sendOn() == null) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "A one-off broadcast needs a send date");
                }
                yield ScheduledBroadcast.once(request.title(), request.body(), request.category(),
                        request.audience(), request.sendOn(), caller.userId());
            }
            case ANNUAL -> {
                if (request.month() == null || request.day() == null) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                            "An annual broadcast needs a month and day");
                }
                yield ScheduledBroadcast.annual(request.title(), request.body(), request.category(),
                        request.audience(), request.month(), request.day(), caller.userId());
            }
        };
        ScheduledBroadcast saved = scheduled.save(entity);
        audit.record(caller.userId(), "SCHEDULED_BROADCAST_CREATE", "scheduled_broadcast", saved.getId(),
                null, Map.of("scheduleType", saved.getScheduleType().name(), "title", saved.getTitle()));
        return toResponse(saved);
    }

    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    @Transactional(readOnly = true)
    public List<ScheduledBroadcastResponse> listScheduled() {
        return scheduled.findAllByOrderByCreatedAtDesc().stream()
                .map(BroadcastService::toResponse).toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ScheduledBroadcastResponse toggleScheduled(AuthPrincipal caller, Long id, boolean active) {
        ScheduledBroadcast entity = scheduled.findById(id)
                .orElseThrow(() -> new NotFoundException("Scheduled broadcast not found"));
        entity.setActive(active);
        audit.record(caller.userId(), "SCHEDULED_BROADCAST_TOGGLE", "scheduled_broadcast", id,
                null, Map.of("active", active));
        return toResponse(entity);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void deleteScheduled(AuthPrincipal caller, Long id) {
        if (!scheduled.existsById(id)) {
            throw new NotFoundException("Scheduled broadcast not found");
        }
        scheduled.deleteById(id);
        audit.record(caller.userId(), "SCHEDULED_BROADCAST_DELETE", "scheduled_broadcast", id, null, null);
    }

    // --- daily automation (called by the scheduler, not over HTTP) ---

    /** Fire every scheduled broadcast that is due on {@code today} and mark it sent. */
    @Transactional
    public int runScheduled(LocalDate today) {
        int fired = 0;
        for (ScheduledBroadcast sb : scheduled.findByActiveTrue()) {
            if (!sb.isDue(today)) {
                continue;
            }
            dispatch(sb.getTitle(), sb.getBody(), sb.getCategory(), sb.getAudience(), sb.getCreatedBy());
            sb.markSent(today);
            fired++;
        }
        if (fired > 0) {
            log.info("Dispatched {} scheduled broadcast(s) for {}", fired, today);
        }
        return fired;
    }

    /** Send an automatic birthday greeting to every member whose birthday is {@code today}. */
    @Transactional
    public int runBirthdays(LocalDate today) {
        if (!settings.bool(SettingKey.BROADCASTS_BIRTHDAY_ENABLED)) {
            return 0;
        }
        List<Member> celebrants = members.findByBirthday(today.getMonthValue(), today.getDayOfMonth());
        if (celebrants.isEmpty()) {
            return 0;
        }
        String title = "Happy Birthday!";
        String body = settings.string(SettingKey.BROADCASTS_BIRTHDAY_MESSAGE);
        for (Member m : celebrants) {
            inApp.notify(m.getUserId(), title, body, NotificationCategory.ANNOUNCEMENT);
        }
        log.info("Sent {} birthday greeting(s) for {}", celebrants.size(), today);
        return celebrants.size();
    }

    // --- internals ---

    /** Fan a message out to an audience: in-app feed + push + a {@link Broadcast} history row. */
    private Broadcast dispatch(String title, String body, NotificationCategory category,
                               BroadcastAudience audience, Long createdBy) {
        List<Long> targets = switch (audience) {
            case ALL_USERS -> users.findAllUserIds();
            case ALL_MEMBERS -> members.findAllMemberUserIds();
        };

        List<UserNotification> batch = targets.stream()
                .map(uid -> UserNotification.of(uid, title, body, category))
                .toList();
        notifications.saveAll(batch);

        Broadcast broadcast = broadcasts.save(Broadcast.of(title, body, category, audience,
                targets.size(), createdBy));

        push.sendToUsers(targets, title, body);
        return broadcast;
    }

    private static BroadcastResponse toResponse(Broadcast b) {
        return new BroadcastResponse(b.getId(), b.getTitle(), b.getBody(), b.getCategory(),
                b.getAudience(), b.getRecipientCount(), b.getCreatedAt());
    }

    private static ScheduledBroadcastResponse toResponse(ScheduledBroadcast b) {
        return new ScheduledBroadcastResponse(b.getId(), b.getTitle(), b.getBody(), b.getCategory(),
                b.getAudience(), b.getScheduleType(), b.getSendOn(), b.getSendMonth(), b.getSendDay(),
                b.isActive(), b.getLastSentOn(), b.getCreatedAt());
    }
}
