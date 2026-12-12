package com.mariam.wallet.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * @param secret      HMAC secret shared with user-service (which signs the tokens)
 * @param publicPaths path prefixes that do not need a token
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, List<String> publicPaths) {
}
