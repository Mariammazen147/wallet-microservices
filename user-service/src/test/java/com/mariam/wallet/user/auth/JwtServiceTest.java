package com.mariam.wallet.user.auth;

import com.mariam.wallet.user.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123456";

    @Test
    void tokenCarriesUserIdEmailAndKycStatus() {
        JwtService jwtService = new JwtService(new JwtProperties(SECRET, Duration.ofHours(1)), Clock.systemUTC());
        User user = new User("mariam@example.com", "Mariam", "hash");
        ReflectionTestUtils.setField(user, "id", 42L);

        String token = jwtService.issueToken(user);

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();
        assertThat(claims.getSubject()).isEqualTo("42");
        assertThat(claims.get("email", String.class)).isEqualTo("mariam@example.com");
        assertThat(claims.get("kyc", String.class)).isEqualTo("UNVERIFIED");
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }
}
