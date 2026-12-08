package com.ajoring.api.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PushTokenRepository extends JpaRepository<PushToken, Long> {

    Optional<PushToken> findByToken(String token);

    List<PushToken> findByUserId(Long userId);

    List<PushToken> findByUserIdInAndPlatform(List<Long> userIds, PushPlatform platform);

    List<PushToken> findByUserIdAndPlatform(Long userId, PushPlatform platform);

    void deleteByToken(String token);
}
