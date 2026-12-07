package com.ajoring.api.notification;

import com.ajoring.api.shared.event.KycReviewedEvent;
import com.ajoring.api.shared.event.PasswordResetRequestedEvent;
import com.ajoring.api.shared.event.UserRegisteredEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * Turns domain events into notifications. Each handler runs asynchronously and
 * only after the publishing transaction commits, so sending email or SMS never
 * blocks or rolls back the business operation that triggered it.
 */
@Component
public class NotificationEventListener {

    private final NotificationService notifications;
    private final NotificationProperties properties;

    public NotificationEventListener(NotificationService notifications, NotificationProperties properties) {
        this.notifications = notifications;
        this.properties = properties;
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserRegistered(UserRegisteredEvent event) {
        notifications.email(event.userId(), event.email(), NotificationType.WELCOME,
                "Welcome to AjoRing", "email/welcome",
                Map.of("email", event.email()));
        if (event.phone() != null && !event.phone().isBlank()) {
            notifications.sms(event.userId(), event.phone(), NotificationType.WELCOME,
                    "Welcome to AjoRing. Your cooperative account is ready.");
        }
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetRequested(PasswordResetRequestedEvent event) {
        String link = properties.frontendBaseUrl() + "/reset-password?token=" + event.rawToken();
        notifications.email(event.userId(), event.email(), NotificationType.PASSWORD_RESET,
                "Reset your AjoRing password", "email/password-reset",
                Map.of("resetLink", link));
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onKycReviewed(KycReviewedEvent event) {
        if (event.approved()) {
            notifications.email(event.userId(), event.email(), NotificationType.KYC_APPROVED,
                    "Your AjoRing KYC is approved", "email/kyc-approved", Map.of());
            if (hasPhone(event.phone())) {
                notifications.sms(event.userId(), event.phone(), NotificationType.KYC_APPROVED,
                        "Good news! Your AjoRing KYC has been approved.");
            }
        } else {
            String reason = event.reason() == null ? "" : event.reason();
            notifications.email(event.userId(), event.email(), NotificationType.KYC_REJECTED,
                    "Action needed on your AjoRing KYC", "email/kyc-rejected",
                    Map.of("reason", reason));
            if (hasPhone(event.phone())) {
                notifications.sms(event.userId(), event.phone(), NotificationType.KYC_REJECTED,
                        "Your AjoRing KYC needs attention: " + reason);
            }
        }
    }

    private static boolean hasPhone(String phone) {
        return phone != null && !phone.isBlank();
    }
}
