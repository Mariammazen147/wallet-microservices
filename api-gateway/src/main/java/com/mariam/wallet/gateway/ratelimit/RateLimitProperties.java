package com.mariam.wallet.gateway.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param capacity        burst size: how many requests a client can make at once
 * @param refillPerSecond how many requests per second are added back to the bucket
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(int capacity, double refillPerSecond) {
}
