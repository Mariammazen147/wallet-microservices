package com.mariam.wallet.gateway.security;

import com.mariam.wallet.gateway.ErrorResponses;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Runs before routing. Validates the Bearer token once, here, and forwards the caller's identity
 * to the services as X-User-Id / X-User-Kyc headers. Any X-User-* header sent by the client is
 * removed first, so nobody can pretend to be another user.
 */
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String KYC_HEADER = "X-User-Kyc";
    public static final int ORDER = -100;

    private final JwtVerifier verifier;
    private final JwtProperties properties;

    public JwtAuthenticationFilter(JwtVerifier verifier, JwtProperties properties) {
        this.verifier = verifier;
        this.properties = properties;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest stripped = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(USER_ID_HEADER);
                    headers.remove(KYC_HEADER);
                })
                .build();

        String path = stripped.getPath().value();
        if (properties.publicPaths().stream().anyMatch(path::startsWith)) {
            return chain.filter(exchange.mutate().request(stripped).build());
        }

        Optional<AuthenticatedUser> user = bearerToken(stripped).flatMap(verifier::verify);
        if (user.isEmpty()) {
            return ErrorResponses.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Missing, invalid or expired access token");
        }

        ServerHttpRequest authenticated = stripped.mutate()
                .header(USER_ID_HEADER, user.get().userId())
                .header(KYC_HEADER, user.get().kycStatus())
                .build();
        return chain.filter(exchange.mutate().request(authenticated).build());
    }

    private static Optional<String> bearerToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return Optional.empty();
        }
        return Optional.of(header.substring("Bearer ".length()).trim());
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
