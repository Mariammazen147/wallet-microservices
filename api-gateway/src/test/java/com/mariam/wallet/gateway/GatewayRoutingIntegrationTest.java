package com.mariam.wallet.gateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import java.time.Duration;

/**
 * Starts the real gateway plus a tiny stub "backend" (Reactor Netty) that echoes the identity
 * headers it receives, to prove routing, header forwarding, 401 and 429 end to end.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.jwt.secret=" + TestTokens.SECRET,
        "app.rate-limit.capacity=3",
        "app.rate-limit.refill-per-second=0.001"
})
class GatewayRoutingIntegrationTest {

    private static DisposableServer backend;

    @Autowired
    private WebTestClient client;

    @BeforeAll
    static void startBackend() {
        backend = HttpServer.create().port(0)
                .route(routes -> routes
                        .get("/api/wallets", (req, res) -> res.header("Content-Type", "application/json")
                                .sendString(Mono.just("{\"seenUserId\":\"" + req.requestHeaders().get("X-User-Id")
                                        + "\",\"seenKyc\":\"" + req.requestHeaders().get("X-User-Kyc") + "\"}")))
                        .post("/api/auth/login", (req, res) -> res.header("Content-Type", "application/json")
                                .sendString(Mono.just("{\"accessToken\":\"stub\"}"))))
                .bindNow();
    }

    @AfterAll
    static void stopBackend() {
        backend.disposeNow();
    }

    @DynamicPropertySource
    static void routesToBackend(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + backend.port();
        registry.add("USER_SERVICE_URL", () -> url);
        registry.add("WALLET_SERVICE_URL", () -> url);
    }

    @Test
    void authenticatedRequestIsRoutedWithIdentityFromTheToken() {
        client.get().uri("/api/wallets")
                .header("Authorization", "Bearer " + TestTokens.token("7", "VERIFIED", Duration.ofMinutes(5)))
                .header("X-User-Id", "999") // spoof attempt
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.seenUserId").isEqualTo("7")
                .jsonPath("$.seenKyc").isEqualTo("VERIFIED");
    }

    @Test
    void requestWithoutTokenNeverReachesTheService() {
        client.get().uri("/api/wallets")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.code").isEqualTo("UNAUTHORIZED")
                .jsonPath("$.path").isEqualTo("/api/wallets");
    }

    @Test
    void internalEndpointsAreNotExposed() {
        client.post().uri("/internal/transfers/abc/debit")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void tooManyRequestsFromOneUserGet429() {
        String token = "Bearer " + TestTokens.token("rate-test-user", "UNVERIFIED", Duration.ofMinutes(5));
        for (int i = 0; i < 3; i++) {
            client.get().uri("/api/wallets").header("Authorization", token).exchange().expectStatus().isOk();
        }
        client.get().uri("/api/wallets").header("Authorization", token)
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("Retry-After", "1")
                .expectBody().jsonPath("$.code").isEqualTo("RATE_LIMITED");
    }
}
