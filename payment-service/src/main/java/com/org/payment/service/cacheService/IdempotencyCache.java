package com.org.payment.service.cacheService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.org.payment.model.dto.cache.CachedIdempotentRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyCache {

    private static final String KEY_PREFIX = "idempotency:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${payment.cache.idempotency-ttl-seconds:86400}")
    private long ttlSeconds;

    public CachedIdempotentRecord get(String key) {

        try {
            String cachedValue = redisTemplate.opsForValue()
                    .get(KEY_PREFIX + key);

            if (cachedValue == null) {
                return null;
            }

            try {
                return objectMapper.readValue(
                        cachedValue,
                        CachedIdempotentRecord.class
                );
            } catch (JsonProcessingException e) {
                log.error("Invalid idempotency cache entry: {}", key, e);

                try {
                    redisTemplate.delete(KEY_PREFIX + key);
                } catch (RuntimeException redisException) {
                    log.warn("Unable to delete invalid Redis cache entry: {}", key);
                }

                return null;
            }

        } catch (RuntimeException e) {
            log.warn(
                    "Redis operation failed. Falling back to database for idempotency key: {}",
                    key,
                    e
            );
            return null;
        }
    }

    public void put(String key, CachedIdempotentRecord record) {

        try {
            String serializedRecord = objectMapper.writeValueAsString(record);

            redisTemplate.opsForValue().set(
                    KEY_PREFIX + key,
                    serializedRecord,
                    Duration.ofSeconds(ttlSeconds)
            );

            log.info("Idempotency record stored in Redis.");

        } catch (JsonProcessingException e) {
            log.error("Failed to serialize idempotency cache record: {}", key, e);
            throw new IllegalStateException(
                    "Failed to serialize idempotency cache record", e
            );

        } catch (RuntimeException e) {
            log.warn(
                    "Redis operation failed. Skipping idempotency cache update for key: {}",
                    key,
                    e
            );
        }
    }

    public void evict(String key) {

        try {
            redisTemplate.delete(KEY_PREFIX + key);

        } catch (RuntimeException e) {
            log.warn(
                    "Redis operation failed. Skipping idempotency cache eviction for key: {}",
                    key,
                    e
            );
        }
    }
}