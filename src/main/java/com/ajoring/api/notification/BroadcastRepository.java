package com.ajoring.api.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BroadcastRepository extends JpaRepository<Broadcast, Long> {

    Page<Broadcast> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
