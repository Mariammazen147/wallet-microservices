package com.mariam.wallet.notification.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mariam.wallet.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes transfer events. If handling throws, the error handler (see KafkaConsumerConfig)
 * retries with a back-off and finally sends the message to the dead-letter topic.
 */
@Component
public class TransferEventListener {

    private static final Logger log = LoggerFactory.getLogger(TransferEventListener.class);

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public TransferEventListener(ObjectMapper objectMapper, NotificationService notificationService) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = "${app.kafka.transfer-events-topic}", groupId = "notification-service")
    public void onTransferEvent(String payload) {
        notificationService.handle(parse(payload));
    }

    @KafkaListener(topics = "${app.kafka.transfer-events-topic}.DLT", groupId = "notification-service-dlt")
    public void onDeadLetter(String payload) {
        // In production this would raise an alert; an operator can fix the cause and replay the message.
        log.error("Transfer event moved to dead-letter topic: {}", payload);
    }

    TransferEvent parse(String payload) {
        try {
            TransferEvent event = objectMapper.readValue(payload, TransferEvent.class);
            if (event.eventId() == null || event.transferId() == null || event.type() == null
                    || event.senderId() == null || event.receiverId() == null || event.amount() == null) {
                throw new InvalidEventException("Transfer event is missing required fields", null);
            }
            return event;
        } catch (JsonProcessingException e) {
            throw new InvalidEventException("Transfer event is not valid JSON", e);
        }
    }
}
