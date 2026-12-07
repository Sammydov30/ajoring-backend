package com.ajoring.api.notification;

import com.ajoring.api.notification.EmailSender.EmailMessage;
import com.ajoring.api.notification.Notification.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Sends notifications and records each attempt. Public contract of the
 * {@code notification} module. Called from async, after-commit event listeners,
 * so a notification failure never affects the business transaction.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final EmailSender emailSender;
    private final SmsSender smsSender;
    private final NotificationProperties properties;

    public NotificationService(NotificationRepository notifications, EmailSender emailSender,
                               SmsSender smsSender, NotificationProperties properties) {
        this.notifications = notifications;
        this.emailSender = emailSender;
        this.smsSender = smsSender;
        this.properties = properties;
    }

    @Transactional
    public void email(Long userId, String to, NotificationType type, String subject,
                      String template, Map<String, Object> variables) {
        Notification record = Notification.of(userId, Channel.EMAIL, to, type, subject);
        try {
            emailSender.send(new EmailMessage(to, subject, template, variables));
            record.markSent();
        } catch (Exception e) {
            log.error("Email '{}' to {} failed: {}", type, to, e.getMessage());
            record.markFailed(e.getMessage());
        }
        notifications.save(record);
    }

    @Transactional
    public void sms(Long userId, String to, NotificationType type, String message) {
        Notification record = Notification.of(userId, Channel.SMS, to, type, null);
        try {
            if (properties.smsEnabled()) {
                smsSender.send(to, message);
            }
            record.markSent();
        } catch (Exception e) {
            log.error("SMS '{}' to {} failed: {}", type, to, e.getMessage());
            record.markFailed(e.getMessage());
        }
        notifications.save(record);
    }
}
