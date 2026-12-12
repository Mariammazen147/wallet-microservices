package com.mariam.wallet.notification.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * This service's own copy of the event contract published by transfer-service.
 * Services share the JSON format, not Java classes, so they can be deployed independently.
 */
public record TransferEvent(UUID eventId, String type, UUID transferId, Long senderId, Long receiverId,
                            BigDecimal amount, String currency, String failureReason, Instant occurredAt) {

    public static final String COMPLETED = "TransferCompleted";
    public static final String FAILED = "TransferFailed";
}
