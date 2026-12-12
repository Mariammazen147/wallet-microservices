package com.mariam.wallet.gateway;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Creates tokens the same way user-service does. */
public final class TestTokens {

    public static final String SECRET = "test-secret-test-secret-test-secret-123456";

    private TestTokens() {
    }

    public static String token(String userId, String kyc, Duration validFor) {
        return token(userId, kyc, validFor, SECRET);
    }

    public static String token(String userId, String kyc, Duration validFor, String secret) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .claim("kyc", kyc)
                .issuedAt(Date.from(now.minusSeconds(5)))
                .expiration(Date.from(now.plus(validFor)))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
