package com.ajoring.api.notification;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.Subscription;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.security.Security;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Web Push (VAPID / RFC 8291) delivery to browsers. A subscription is stored as
 * the JSON the browser's PushManager produces ({@code endpoint} plus
 * {@code keys.p256dh}/{@code keys.auth}); this encrypts a small payload for each
 * one and posts it to the subscription's endpoint.
 *
 * <p>Entirely inert until a VAPID keypair is configured ({@code app.push.web.*}):
 * {@link #isConfigured()} is then false and nothing is sent. The underlying push
 * client is built lazily on first use, and every send is best-effort - a failure
 * is logged, never thrown. A subscription the push service reports as gone
 * (404/410) is returned so the caller can prune it.
 */
@Component
public class WebPushSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushSender.class);

    private final PushProperties properties;
    private final ObjectMapper mapper =
            new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private volatile nl.martijndwars.webpush.PushService delegate;

    public WebPushSender(PushProperties properties) {
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.web().configured();
    }

    /**
     * Send to each subscription JSON. Returns the subscriptions the push service
     * reported as expired or gone (HTTP 404/410), so they can be deleted.
     */
    public List<String> send(List<String> subscriptionsJson, String title, String body) {
        List<String> gone = new ArrayList<>();
        if (!isConfigured() || subscriptionsJson.isEmpty()) {
            return gone;
        }
        String payload;
        nl.martijndwars.webpush.PushService service;
        try {
            payload = mapper.writeValueAsString(Map.of("title", title, "body", body));
            service = delegate();
        } catch (Exception e) {
            log.warn("Web push unavailable: {}", e.getMessage());
            return gone;
        }
        for (String json : subscriptionsJson) {
            try {
                Subscription sub = mapper.readValue(json, Subscription.class);
                HttpResponse response = service.send(new Notification(sub, payload));
                int status = response.getStatusLine().getStatusCode();
                if (status == 404 || status == 410) {
                    gone.add(json);
                } else if (status >= 400) {
                    log.warn("Web push rejected with status {}", status);
                }
            } catch (Exception e) {
                log.warn("Web push to one subscription failed: {}", e.getMessage());
            }
        }
        return gone;
    }

    private nl.martijndwars.webpush.PushService delegate() throws Exception {
        nl.martijndwars.webpush.PushService d = this.delegate;
        if (d == null) {
            synchronized (this) {
                if (this.delegate == null) {
                    if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                        Security.addProvider(new BouncyCastleProvider());
                    }
                    this.delegate = new nl.martijndwars.webpush.PushService(
                            properties.web().publicKey(),
                            properties.web().privateKey(),
                            properties.web().subject());
                }
                d = this.delegate;
            }
        }
        return d;
    }
}
