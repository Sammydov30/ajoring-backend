package com.ajoring.api.auth;

import com.ajoring.api.shared.security.AuthProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Per-IP login rate limit backed by Redis (fixed one-minute window). It fails
 * open: if Redis is unreachable, logins are allowed rather than blocked - a
 * limiter outage must not lock everyone out. Account lockout (in the users
 * table) is the durable second line of defense.
 */
@Component
public class LoginRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginRateLimiter.class);
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final StringRedisTemplate redis;
    private final int limitPerMinute;

    public LoginRateLimiter(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.limitPerMinute = properties.loginRateLimitPerMinute();
    }

    /** @return true if the attempt is allowed, false if the per-minute limit is exceeded. */
    public boolean tryAcquire(String ip) {
        String key = "rate:login:" + ip;
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, WINDOW);
            }
            return count == null || count <= limitPerMinute;
        } catch (DataAccessException ex) {
            log.warn("Login rate limiter unavailable, allowing request: {}", ex.getMessage());
            return true;
        }
    }
}
