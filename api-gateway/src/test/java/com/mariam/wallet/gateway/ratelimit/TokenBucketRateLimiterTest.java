package com.mariam.wallet.gateway.ratelimit;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketRateLimiterTest {

    private final AtomicLong now = new AtomicLong(0);
    private final TokenBucketRateLimiter limiter =
            new TokenBucketRateLimiter(new RateLimitProperties(3, 1.0), now::get);

    @Test
    void allowsABurstUpToCapacityThenBlocks() {
        assertThat(limiter.tryConsume("user:1")).isTrue();
        assertThat(limiter.tryConsume("user:1")).isTrue();
        assertThat(limiter.tryConsume("user:1")).isTrue();
        assertThat(limiter.tryConsume("user:1")).isFalse();
    }

    @Test
    void tokensRefillOverTime() {
        for (int i = 0; i < 3; i++) {
            limiter.tryConsume("user:1");
        }
        assertThat(limiter.tryConsume("user:1")).isFalse();

        now.addAndGet(1_000_000_000L); // one second later -> one new token

        assertThat(limiter.tryConsume("user:1")).isTrue();
        assertThat(limiter.tryConsume("user:1")).isFalse();
    }

    @Test
    void refillNeverExceedsCapacity() {
        now.addAndGet(60_000_000_000L); // idle for a minute

        int allowed = 0;
        for (int i = 0; i < 10; i++) {
            if (limiter.tryConsume("user:2")) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(3);
    }

    @Test
    void eachClientHasItsOwnBucket() {
        for (int i = 0; i < 3; i++) {
            limiter.tryConsume("user:1");
        }
        assertThat(limiter.tryConsume("user:1")).isFalse();
        assertThat(limiter.tryConsume("ip:10.0.0.1")).isTrue();
    }
}
