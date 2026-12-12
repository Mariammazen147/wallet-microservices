package com.mariam.wallet.gateway.security;

import com.mariam.wallet.gateway.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationFilterTest {

    private final JwtProperties properties = new JwtProperties(TestTokens.SECRET, List.of("/api/auth/"));
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(new JwtVerifier(properties), properties);
    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(exchange);
        return Mono.empty();
    };

    @Test
    void validTokenForwardsUserIdAndKycHeaders() {
        String token = TestTokens.token("42", "VERIFIED", Duration.ofMinutes(5));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/wallets")
                .header("Authorization", "Bearer " + token));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get().getRequest().getHeaders().getFirst("X-User-Id")).isEqualTo("42");
        assertThat(forwarded.get().getRequest().getHeaders().getFirst("X-User-Kyc")).isEqualTo("VERIFIED");
    }

    @Test
    void spoofedUserHeaderIsReplacedByTheTokenIdentity() {
        String token = TestTokens.token("42", "UNVERIFIED", Duration.ofMinutes(5));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/wallets")
                .header("Authorization", "Bearer " + token)
                .header("X-User-Id", "1")
                .header("X-User-Kyc", "VERIFIED"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get().getRequest().getHeaders().get("X-User-Id")).containsExactly("42");
        assertThat(forwarded.get().getRequest().getHeaders().get("X-User-Kyc")).containsExactly("UNVERIFIED");
    }

    @Test
    void publicPathPassesWithoutTokenButSpoofedHeadersAreRemoved() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login")
                .header("X-User-Id", "1"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNotNull();
        assertThat(forwarded.get().getRequest().getHeaders().containsKey("X-User-Id")).isFalse();
    }

    @Test
    void missingTokenIsRejectedWith401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/wallets"));

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("\"code\":\"UNAUTHORIZED\"");
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void expiredTokenIsRejected() {
        String token = TestTokens.token("42", "VERIFIED", Duration.ofSeconds(-1));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/wallets")
                .header("Authorization", "Bearer " + token));

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String forged = TestTokens.token("42", "VERIFIED", Duration.ofMinutes(5),
                "another-secret-another-secret-another-secret");
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/transfers")
                .header("Authorization", "Bearer " + forged));

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(forwarded.get()).isNull();
    }
}
