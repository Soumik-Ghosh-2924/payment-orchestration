package com.org.payment.service.cacheService;

import com.org.payment.model.enums.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentStatusPollingCache {

    private static final String KEY_PREFIX = "paymentStatus:";

    private final StringRedisTemplate redisTemplate;

    @Value("${payment.cache.payment-status-ttl-seconds:300}")
    private long ttlSeconds;

    public void put(String paymentId, PaymentStatus status) {
        try {
            redisTemplate.opsForValue().set(
                    KEY_PREFIX + paymentId,
                    status.name(),
                    Duration.ofSeconds(ttlSeconds)
            );

            log.info("Payment status cached in Redis: {}", paymentId);

        } catch (RuntimeException e) {
            log.warn(
                    "Redis unavailable. Skipping payment status cache update for: {}",
                    paymentId, e
            );
        }
    }

    public PaymentStatus get(String paymentId) {
        String cachedStatus;

        try {
            cachedStatus = redisTemplate.opsForValue()
                    .get(KEY_PREFIX + paymentId);

        } catch (RuntimeException e) {
            log.warn(
                    "Redis unavailable. Falling back to database for payment: {}",
                    paymentId, e
            );
            return null;
        }

        if (cachedStatus == null) {
            return null;
        }

        try {
            return PaymentStatus.valueOf(cachedStatus);

        } catch (IllegalArgumentException e) {
            log.warn(
                    "Invalid payment status found in Redis for payment: {}. "
                            + "Falling back to database.",
                    paymentId
            );

            evict(paymentId);
            return null;
        }
    }

    public void evict(String paymentId) {
        try {
            redisTemplate.delete(KEY_PREFIX + paymentId);

        } catch (RuntimeException e) {
            log.warn(
                    "Redis unavailable. Skipping cache eviction for payment: {}",
                    paymentId, e
            );
        }
    }
}