package com.mariam.wallet.transfer.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.Transfer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

/**
 * Calls wallet-service's internal transfer-step API. Every step is keyed by the transfer id,
 * so calling the same step twice is safe (wallet-service applies it only once).
 */
@Component
public class WalletClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public WalletClient(RestClient.Builder builder, @Value("${app.wallet-service.url}") String baseUrl,
                        ObjectMapper objectMapper) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.objectMapper = objectMapper;
    }

    public void debit(Transfer transfer) {
        call("debit", transfer, transfer.getSenderId());
    }

    public void credit(Transfer transfer) {
        call("credit", transfer, transfer.getReceiverId());
    }

    public void refund(Transfer transfer) {
        call("refund", transfer, transfer.getSenderId());
    }

    private void call(String step, Transfer transfer, Long userId) {
        try {
            restClient.post()
                    .uri("/internal/transfers/{id}/{step}", transfer.getId(), step)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new StepRequest(userId, transfer.getCurrency(), transfer.getAmount()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            throw new WalletClientException(e.getStatusCode().value(), errorCode(e.getResponseBodyAsString()));
        } catch (HttpServerErrorException | ResourceAccessException e) {
            throw new WalletUnavailableException(step, e);
        }
    }

    private String errorCode(String body) {
        try {
            JsonNode code = objectMapper.readTree(body).get("code");
            return code == null ? "UNKNOWN" : code.asText();
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }

    record StepRequest(Long userId, CurrencyCode currency, BigDecimal amount) {
    }
}
