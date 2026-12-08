package com.ajoring.api.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Device push registration and delivery. Mobile uses Expo's push service, which
 * is free and needs no server credentials, so it works in development out of the
 * box; Web Push (VAPID) delivery is added separately and is a no-op until a
 * keypair is configured. Sending is always best-effort: a push failure is logged
 * and never propagates to the caller's transaction.
 */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);
    private static final int EXPO_BATCH = 100;

    private final PushTokenRepository tokens;
    private final PushProperties properties;
    private final WebPushSender webPush;

    public PushService(PushTokenRepository tokens, PushProperties properties, WebPushSender webPush) {
        this.tokens = tokens;
        this.properties = properties;
        this.webPush = webPush;
    }

    /** Register (or re-point) a device token to this user. Idempotent on the token value. */
    @Transactional
    public void register(Long userId, PushPlatform platform, String token) {
        tokens.findByToken(token).ifPresentOrElse(
                existing -> existing.refresh(userId),
                () -> tokens.save(PushToken.of(userId, platform, token)));
    }

    @Transactional
    public void unregister(String token) {
        tokens.deleteByToken(token);
    }

    /** Push a notification to every device the given users have registered. Best-effort. */
    @Transactional
    public void sendToUsers(List<Long> userIds, String title, String body) {
        if (userIds.isEmpty()) {
            return;
        }
        try {
            List<String> expoTokens = tokens.findByUserIdInAndPlatform(userIds, PushPlatform.EXPO)
                    .stream().map(PushToken::getToken).toList();
            sendExpo(expoTokens, title, body);
        } catch (Exception e) {
            log.warn("Expo push to {} users failed: {}", userIds.size(), e.getMessage());
        }
        try {
            List<String> webSubs = tokens.findByUserIdInAndPlatform(userIds, PushPlatform.WEB)
                    .stream().map(PushToken::getToken).toList();
            List<String> gone = webPush.send(webSubs, title, body);
            // Prune subscriptions the push service reported as expired or gone.
            gone.forEach(tokens::deleteByToken);
        } catch (Exception e) {
            log.warn("Web push to {} users failed: {}", userIds.size(), e.getMessage());
        }
    }

    public void sendToUser(Long userId, String title, String body) {
        sendToUsers(List.of(userId), title, body);
    }

    private void sendExpo(List<String> expoTokens, String title, String body) {
        if (!properties.expo().enabled() || expoTokens.isEmpty()) {
            return;
        }
        RestClient client = RestClient.create();
        for (int i = 0; i < expoTokens.size(); i += EXPO_BATCH) {
            List<Map<String, Object>> messages = expoTokens.subList(i, Math.min(i + EXPO_BATCH, expoTokens.size()))
                    .stream()
                    .map(t -> Map.<String, Object>of("to", t, "title", title, "body", body, "sound", "default"))
                    .toList();
            client.post()
                    .uri(properties.expo().baseUrl() + "/--/api/v2/push/send")
                    .header("Content-Type", "application/json")
                    .body(messages)
                    .retrieve()
                    .toBodilessEntity();
        }
    }
}
