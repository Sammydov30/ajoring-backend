package com.ajoring.api.shared.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;
import java.util.Map;

/**
 * Redis-backed cache abstraction. Caches are read-through with explicit TTLs so
 * a stale value can never outlive its window. Caching is applied only to stable
 * reference data (never balances, which must always be read from the ledger).
 *
 * <p>Fails open: if Redis is unreachable the {@link CacheErrorHandler} swallows
 * the error and the call falls through to the source (the database), so a cache
 * outage degrades performance rather than taking the API down. This mirrors the
 * login rate limiter's fail-open stance.
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    /** GL account ids by type: seeded once by migration and never changed. */
    public static final String GL_ACCOUNT_IDS = "glAccountIds";

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(10))
                .disableCachingNullValues();

        Map<String, RedisCacheConfiguration> perCache = Map.of(
                // GL accounts are immutable reference data; a long TTL is safe.
                GL_ACCOUNT_IDS, defaults.entryTtl(Duration.ofHours(12)));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .withInitialCacheConfigurations(perCache)
                .build();
    }

    @Bean
    @Override
    public CacheErrorHandler errorHandler() {
        return new FailOpenCacheErrorHandler();
    }

    /** Logs and ignores cache failures so a Redis outage never fails a request. */
    static class FailOpenCacheErrorHandler extends SimpleCacheErrorHandler {

        private static final Logger log = LoggerFactory.getLogger(FailOpenCacheErrorHandler.class);

        @Override
        public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
            log.warn("Cache get failed (cache={}, key={}); falling through to source", cache.getName(), key, exception);
        }

        @Override
        public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
            log.warn("Cache put failed (cache={}, key={}); ignoring", cache.getName(), key, exception);
        }

        @Override
        public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
            log.warn("Cache evict failed (cache={}, key={}); ignoring", cache.getName(), key, exception);
        }

        @Override
        public void handleCacheClearError(RuntimeException exception, Cache cache) {
            log.warn("Cache clear failed (cache={}); ignoring", cache.getName(), exception);
        }
    }
}
