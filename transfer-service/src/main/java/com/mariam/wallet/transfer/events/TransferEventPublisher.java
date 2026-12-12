package com.mariam.wallet.transfer.events;

import com.mariam.wallet.transfer.domain.Transfer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends TransferCompleted / TransferFailed events. The transfer id is the message key, so all
 * events of one transfer land on the same partition and keep their order.
 */
@Component
public class TransferEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(TransferEventPublisher.class);

    private final KafkaTemplate<String, TransferEvent> kafkaTemplate;
    private final String topic;

    public TransferEventPublisher(KafkaTemplate<String, TransferEvent> kafkaTemplate,
                                  @Value("${app.kafka.transfer-events-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    public void publish(Transfer transfer) {
        TransferEvent event = TransferEvent.of(transfer);
        kafkaTemplate.send(topic, transfer.getId().toString(), event)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        // Known gap: the transfer is saved but the event is lost. See "things I'd improve" (outbox).
                        log.error("Failed to publish {} for transfer {}", event.type(), transfer.getId(), error);
                    } else {
                        log.info("Published {} for transfer {}", event.type(), transfer.getId());
                    }
                });
    }
}
