package com.ajoring.api.notification;

import java.util.Map;

/** Sends a templated HTML email. Implementations may be disabled (no-op) by configuration. */
public interface EmailSender {

    void send(EmailMessage message);

    record EmailMessage(String to, String subject, String templateName, Map<String, Object> variables) {
    }
}
