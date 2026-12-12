package com.mariam.wallet.transfer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mariam.wallet.transfer.client.WalletClient;
import com.mariam.wallet.transfer.client.WalletClientException;
import com.mariam.wallet.transfer.domain.Transfer;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full Spring context with H2 and an embedded Kafka broker. Only the HTTP call to wallet-service
 * is mocked. Checks the HTTP API, idempotency, the database and the published Kafka events together.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EmbeddedKafka(partitions = 1, topics = "transfer-events")
class TransferFlowIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @MockitoBean
    private WalletClient walletClient;

    private Consumer<String, String> consumer;

    @BeforeEach
    void subscribe() {
        Map<String, Object> props = KafkaTestUtils.consumerProps("test-" + UUID.randomUUID(), "false", broker);
        consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer())
                .createConsumer();
        broker.consumeFromAnEmbeddedTopic(consumer, "transfer-events");
    }

    @AfterEach
    void close() {
        consumer.close();
    }

    @Test
    void retriedRequestWithSameKeyChargesOnceAndPublishesOneEvent() throws Exception {
        String body = "{\"receiverId\":20,\"amount\":250.00,\"currency\":\"EGP\",\"note\":\"lunch\"}";

        String first = mvc.perform(post("/api/transfers").header("X-User-Id", "10").header("X-User-Kyc", "VERIFIED")
                        .header("Idempotency-Key", "order-123").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();

        String transferId = objectMapper.readTree(first).get("id").asText();

        mvc.perform(post("/api/transfers").header("X-User-Id", "10").header("X-User-Kyc", "VERIFIED")
                        .header("Idempotency-Key", "order-123").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(transferId));

        verify(walletClient, times(1)).debit(any(Transfer.class));
        verify(walletClient, times(1)).credit(any(Transfer.class));

        List<ConsumerRecord<String, String>> events = eventsFor(transferId);
        assertThat(events).hasSize(1);
        ConsumerRecord<String, String> record = events.get(0);
        JsonNode event = objectMapper.readTree(record.value());
        assertThat(record.key()).isEqualTo(event.get("transferId").asText());
        assertThat(event.get("type").asText()).isEqualTo("TransferCompleted");
        assertThat(event.get("senderId").asLong()).isEqualTo(10);
        assertThat(event.get("receiverId").asLong()).isEqualTo(20);
        assertThat(event.get("amount").decimalValue()).isEqualByComparingTo("250.00");
        assertThat(record.headers().lastHeader("__TypeId__")).isNull();
    }

    @Test
    void failedDebitPublishesTransferFailedAndDoesNotCountTowardsLimit() throws Exception {
        doThrow(new WalletClientException(422, "INSUFFICIENT_FUNDS")).when(walletClient).debit(any(Transfer.class));

        String response = mvc.perform(post("/api/transfers").header("X-User-Id", "30").header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"receiverId\":40,\"amount\":4000.00}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("INSUFFICIENT_FUNDS"))
                .andReturn().getResponse().getContentAsString();

        List<ConsumerRecord<String, String>> events = eventsFor(objectMapper.readTree(response).get("id").asText());
        assertThat(events).hasSize(1);
        JsonNode event = objectMapper.readTree(events.get(0).value());
        assertThat(event.get("type").asText()).isEqualTo("TransferFailed");
        assertThat(event.get("failureReason").asText()).isEqualTo("INSUFFICIENT_FUNDS");

        // UNVERIFIED limit is 5000 EGP; the failed 4000 must not count, so another 4000 is still allowed
        doNothing().when(walletClient).debit(any(Transfer.class));
        mvc.perform(post("/api/transfers").header("X-User-Id", "30").header("Idempotency-Key", "k-2")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"receiverId\":40,\"amount\":4000.00}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        // ...but now 4000 is used, so 1000.01 more would go over 5000
        mvc.perform(post("/api/transfers").header("X-User-Id", "30").header("Idempotency-Key", "k-3")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"receiverId\":40,\"amount\":1000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
    }

    /** Reads the topic for a few seconds and keeps only the events of one transfer (other tests share the topic). */
    private List<ConsumerRecord<String, String>> eventsFor(String transferId) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(250))) {
                if (transferId.equals(record.key())) {
                    found.add(record);
                }
            }
        }
        return found;
    }

    @Test
    void transferOverTheDailyLimitIsRejectedBeforeAnyMoneyMoves() throws Exception {
        mvc.perform(post("/api/transfers").header("X-User-Id", "50").header("Idempotency-Key", "big")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"receiverId\":60,\"amount\":5000.01}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
    }
}
