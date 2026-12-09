package com.ajoring.api.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Runs the broadcast automation once a day: dispatches scheduled broadcasts that
 * are due and sends automatic birthday greetings. The time is configurable via
 * {@code app.broadcasts.schedule-cron} (default 08:00 every day). Each run is
 * best-effort: a failure in one part is logged and does not stop the other.
 */
@Component
public class BroadcastScheduler {

    private static final Logger log = LoggerFactory.getLogger(BroadcastScheduler.class);

    private final BroadcastService broadcasts;

    public BroadcastScheduler(BroadcastService broadcasts) {
        this.broadcasts = broadcasts;
    }

    @Scheduled(cron = "${app.broadcasts.schedule-cron:0 0 8 * * *}", zone = "${app.broadcasts.schedule-zone:Africa/Lagos}")
    public void runDaily() {
        LocalDate today = LocalDate.now();
        try {
            broadcasts.runScheduled(today);
        } catch (RuntimeException e) {
            log.error("Scheduled-broadcast dispatch failed for {}", today, e);
        }
        try {
            broadcasts.runBirthdays(today);
        } catch (RuntimeException e) {
            log.error("Birthday-greeting dispatch failed for {}", today, e);
        }
    }
}
