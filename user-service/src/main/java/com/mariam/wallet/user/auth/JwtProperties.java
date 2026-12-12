package com.mariam.wallet.user.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param secret HMAC key shared with the API gateway (at least 32 bytes for HS256)
 * @param ttl    how long an issued token stays valid
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration ttl) {
}
