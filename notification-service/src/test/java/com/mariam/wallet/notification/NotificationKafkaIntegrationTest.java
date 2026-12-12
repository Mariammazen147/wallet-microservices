package com.mariam.wallet.notification;

import com.mariam.wallet.notification.domain.Notification;
import com.mariam.wallet.notification.domain.NotificationRepository;
import com.mariam.wallet.notification.service.LoggingEmailSender;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/**
 * Real Kafka broker (embedded, in-memory) + real listener + H2. Retry is 2 attempts, 100 ms apart (test profile).
 */
@SpringBootTest
@ActiveProfiles("test")
@EmbeddedKafka(partitions = 1, topics = {"transfer-events", "transfer-events.DLT"})
class NotificationKafkaIntegrationTest {

    private static final String TOPIC = "transfer-events";

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private NotificationRepository notifications;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @MockitoSpyBean
    private LoggingEmailSender emailSender;

    @Test
    void completedEventCreatesNotificationsForBothUsers() {
        UUID transferId = UUID.randomUUID();
        kafkaTemplate.send(TOPIC, transferId.toString(), eventJson(UUID.randomUUID(), transferId, 100L, 200L));

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(notifications.findByTransferId(transferId)).extracting(Notification::getUserId)
                        .containsExactlyInAnyOrder(100L, 200L));
    }

    @Test
    void duplicateDeliveryOfTheSameEventNotifiesOnce() {
        UUID eventId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        String json = eventJson(eventId, transferId, 101L, 201L);
        kafkaTemplate.send(TOPIC, transferId.toString(), json);
        kafkaTemplate.send(TOPIC, transferId.toString(), json);
        // a marker event sent after both duplicates: once it is processed, the duplicates were too
        UUID markerTransfer = UUID.randomUUID();
        kafkaTemplate.send(TOPIC, transferId.toString(), eventJson(UUID.randomUUID(), markerTransfer, 101L, 201L));

        await().atMost(Duration.ofSeconds(15)).until(() -> notifications.findByTransferId(markerTransfer).size() == 2);
        assertThat(notifications.findByTransferId(transferId)).hasSize(2);
    }

    @Test
    void temporaryFailureIsRetriedAndThenSucceeds() {
        doThrow(new IllegalStateException("SMTP down"))
                .doCallRealMethod()
                .when(emailSender).send(eq(102L), any(), any());
        UUID transferId = UUID.randomUUID();

        kafkaTemplate.send(TOPIC, transferId.toString(), eventJson(UUID.randomUUID(), transferId, 102L, 202L));

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(notifications.findByTransferId(transferId)).hasSize(2));
        verify(emailSender, atLeast(2)).send(eq(102L), any(), any());
    }

    @Test
    void poisonMessageAndPermanentFailureEndUpInTheDeadLetterTopic() {
        Consumer<String, String> dltConsumer = new DefaultKafkaConsumerFactory<>(
                KafkaTestUtils.consumerProps("dlt-check-" + UUID.randomUUID(), "false", broker),
                new StringDeserializer(), new StringDeserializer()).createConsumer();
        broker.consumeFromAnEmbeddedTopic(dltConsumer, TOPIC + ".DLT");

        doThrow(new IllegalStateException("mailbox full")).when(emailSender).send(eq(999L), any(), any());
        UUID failingTransfer = UUID.randomUUID();
        kafkaTemplate.send(TOPIC, "poison", "this is not json");
        kafkaTemplate.send(TOPIC, failingTransfer.toString(), eventJson(UUID.randomUUID(), failingTransfer, 999L, 203L));

        List<String> keys = new ArrayList<>();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            for (ConsumerRecord<String, String> record : dltConsumer.poll(Duration.ofMillis(200))) {
                keys.add(record.key());
            }
            assertThat(keys).contains("poison", failingTransfer.toString());
        });
        dltConsumer.close();

        // 1 first attempt + 2 retries, then given up; nothing half-saved thanks to the rollback
        verify(emailSender, atLeast(3)).send(eq(999L), any(), any());
        assertThat(notifications.findByTransferId(failingTransfer)).isEmpty();
        doCallRealMethod().when(emailSender).send(anyLong(), any(), any());
    }

    private static String eventJson(UUID eventId, UUID transferId, long sender, long receiver) {
        return """
                {"eventId":"%s","type":"TransferCompleted","transferId":"%s","senderId":%d,"receiverId":%d,
                 "amount":50.00,"currency":"EGP","failureReason":null,"occurredAt":"2026-03-01T10:00:00Z"}
                """.formatted(eventId, transferId, sender, receiver);
    }
}
