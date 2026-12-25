package com.ujjaval.ecommerce.commondataservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Caches storefront responses in Redis as JSON. Every catalog change bumps a version number that is part
 * of each key, so stale entries are never read again and simply expire. If Redis is unavailable the
 * value is computed directly, so the store keeps working without the cache.
 */
@Component
public class CatalogCache {

    private static final Logger log = LoggerFactory.getLogger(CatalogCache.class);
    private static final String VERSION_KEY = "catalog:version";

    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final boolean enabled;
    private final Duration ttl;

    public CatalogCache(ObjectProvider<StringRedisTemplate> redis, JsonMapper json,
                        @Value("${catalog.cache.enabled:true}") boolean enabled,
                        @Value("${catalog.cache.ttl-seconds:600}") long ttlSeconds) {
        this.redis = redis.getIfAvailable();
        this.json = json;
        this.enabled = enabled && this.redis != null;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public <T> T get(String key, Class<T> type, Supplier<T> loader) {
        if (!enabled) {
            return loader.get();
        }
        String fullKey;
        try {
            String version = redis.opsForValue().get(VERSION_KEY);
            fullKey = "catalog:" + (version == null ? "0" : version) + ":" + key;
            String cached = redis.opsForValue().get(fullKey);
            if (cached != null) {
                return json.readValue(cached, type);
            }
        } catch (RuntimeException e) {
            log.warn("Catalog cache unavailable, reading from the database: {}", e.getMessage());
            return loader.get();
        }
        T value = loader.get();
        try {
            redis.opsForValue().set(fullKey, json.writeValueAsString(value), ttl);
        } catch (RuntimeException e) {
            log.warn("Could not store a catalog cache entry: {}", e.getMessage());
        }
        return value;
    }

    /** Makes every cached entry stale, after the current transaction commits. */
    public void invalidate() {
        if (!enabled) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    bumpVersion();
                }
            });
        } else {
            bumpVersion();
        }
    }

    private void bumpVersion() {
        try {
            redis.opsForValue().increment(VERSION_KEY);
        } catch (RuntimeException e) {
            log.warn("Could not invalidate the catalog cache: {}", e.getMessage());
        }
    }
}
