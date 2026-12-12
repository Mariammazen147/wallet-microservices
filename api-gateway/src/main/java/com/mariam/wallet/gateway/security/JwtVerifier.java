package com.mariam.wallet.gateway.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Checks the token's signature and expiry. Returns empty for any invalid token. */
@Component
public class JwtVerifier {

    private final SecretKey key;

    public JwtVerifier(JwtProperties properties) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public Optional<AuthenticatedUser> verify(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (claims.getSubject() == null) {
                return Optional.empty();
            }
            String kyc = claims.get("kyc", String.class);
            return Optional.of(new AuthenticatedUser(claims.getSubject(), kyc == null ? "UNVERIFIED" : kyc));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty(); // bad signature, expired, malformed...
        }
    }
}
