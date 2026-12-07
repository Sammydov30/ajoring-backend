package com.ajoring.api.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Development SMS simulator: logs the message instead of calling a provider.
 * The message is also recorded in the notifications table by NotificationService,
 * so simulated SMS are visible without an external gateway.
 */
@Component
public class LoggingSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

    @Override
    public void send(String to, String message) {
        log.info("\n========== SIMULATED SMS ==========\n  to: {}\n  message: {}\n===================================", to, message);
    }
}
