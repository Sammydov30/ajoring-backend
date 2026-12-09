package com.ajoring.api.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's scheduled-task support so time-driven jobs (such as the daily
 * broadcast dispatch) run on their cron. Jobs themselves live with their feature.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
