package com.mariam.wallet.transfer.client;

import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.Transfer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@RestClientTest(components = WalletClient.class, properties = "app.wallet-service.url=http://wallet-service")
class WalletClientTest {

    @Autowired
    private WalletClient client;

    @Autowired
    private MockRestServiceServer server;

    private final Transfer transfer =
            new Transfer("key", "hash", 1L, 2L, CurrencyCode.EGP, new BigDecimal("75.50"), null, Instant.now());

    @Test
    void debitPostsSenderAndAmountToInternalApi() {
        server.expect(requestTo("http://wallet-service/internal/transfers/" + transfer.getId() + "/debit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"userId\":1,\"currency\":\"EGP\",\"amount\":75.50}"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatCode(() -> client.debit(transfer)).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void clientErrorIsMappedWithItsErrorCode() {
        server.expect(requestTo("http://wallet-service/internal/transfers/" + transfer.getId() + "/credit"))
                .andExpect(content().json("{\"userId\":2}"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":404,\"code\":\"WALLET_NOT_FOUND\"}"));

        assertThatThrownBy(() -> client.credit(transfer))
                .isInstanceOfSatisfying(WalletClientException.class, e -> {
                    org.assertj.core.api.Assertions.assertThat(e.getStatus()).isEqualTo(404);
                    org.assertj.core.api.Assertions.assertThat(e.getCode()).isEqualTo("WALLET_NOT_FOUND");
                });
    }

    @Test
    void serverErrorMeansOutcomeUnknown() {
        server.expect(requestTo("http://wallet-service/internal/transfers/" + transfer.getId() + "/refund"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.refund(transfer)).isInstanceOf(WalletUnavailableException.class);
    }
}
