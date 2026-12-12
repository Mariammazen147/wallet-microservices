package com.mariam.wallet.gateway.ratelimit;

import com.mariam.wallet.gateway.ErrorResponses;
import com.mariam.wallet.gateway.security.JwtAuthenticationFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * Runs right after authentication. Logged-in users are limited per user id; anonymous calls
 * (login/register) per IP address, which also slows down password-guessing attacks.
 */
@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

    private final TokenBucketRateLimiter limiter;

    public RateLimitFilter(TokenBucketRateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (limiter.tryConsume(clientKey(exchange))) {
            return chain.filter(exchange);
        }
        exchange.getResponse().getHeaders().set("Retry-After", "1");
        return ErrorResponses.write(exchange, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Too many requests, slow down");
    }

    static String clientKey(ServerWebExchange exchange) {
        String userId = exchange.getRequest().getHeaders().getFirst(JwtAuthenticationFilter.USER_ID_HEADER);
        if (userId != null) {
            return "user:" + userId;
        }
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return "ip:" + (remote == null ? "unknown" : remote.getAddress().getHostAddress());
    }

    @Override
    public int getOrder() {
        return JwtAuthenticationFilter.ORDER + 10;
    }
}
