package com.ajoring.api.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduledBroadcastRepository extends JpaRepository<ScheduledBroadcast, Long> {

    List<ScheduledBroadcast> findByActiveTrue();

    List<ScheduledBroadcast> findAllByOrderByCreatedAtDesc();
}
