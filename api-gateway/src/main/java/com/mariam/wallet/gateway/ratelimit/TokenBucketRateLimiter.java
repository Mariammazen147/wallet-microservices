package com.mariam.wallet.gateway.ratelimit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory token bucket per client key. Each request takes one token; tokens refill at a fixed
 * rate up to the capacity. Simple and fast, but only correct for ONE gateway instance; with several
 * instances the buckets would have to live in Redis (Spring Cloud Gateway's RedisRateLimiter).
 */
@Component
public class TokenBucketRateLimiter {

    private final int capacity;
    private final double refillPerNano;
    private final LongSupplier nanoClock;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public TokenBucketRateLimiter(RateLimitProperties properties) {
        this(properties, System::nanoTime);
    }

    /** Lets tests control time. */
    TokenBucketRateLimiter(RateLimitProperties properties, LongSupplier nanoClock) {
        this.capacity = properties.capacity();
        this.refillPerNano = properties.refillPerSecond() / 1_000_000_000d;
        this.nanoClock = nanoClock;
    }

    public boolean tryConsume(String key) {
        return buckets.computeIfAbsent(key, k -> new Bucket(capacity, nanoClock.getAsLong())).tryConsume();
    }

    private final class Bucket {

        private double tokens;
        private long lastRefill;

        private Bucket(double tokens, long now) {
            this.tokens = tokens;
            this.lastRefill = now;
        }

        synchronized boolean tryConsume() {
            long now = nanoClock.getAsLong();
            tokens = Math.min(capacity, tokens + (now - lastRefill) * refillPerNano);
            lastRefill = now;
            if (tokens >= 1) {
                tokens -= 1;
                return true;
            }
            return false;
        }
    }
}
