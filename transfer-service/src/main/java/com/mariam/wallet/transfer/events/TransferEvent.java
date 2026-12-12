package com.mariam.wallet.transfer.events;

import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Published to the "transfer-events" topic when a transfer reaches a final state.
 * {@code eventId} lets consumers ignore duplicates (Kafka delivers at-least-once).
 */
public record TransferEvent(UUID eventId, String type, UUID transferId, Long senderId, Long receiverId,
                            BigDecimal amount, String currency, String failureReason, Instant occurredAt) {

    public static final String COMPLETED = "TransferCompleted";
    public static final String FAILED = "TransferFailed";

    public static TransferEvent of(Transfer transfer) {
        String type = transfer.getStatus() == TransferStatus.COMPLETED ? COMPLETED : FAILED;
        return new TransferEvent(UUID.randomUUID(), type, transfer.getId(), transfer.getSenderId(),
                transfer.getReceiverId(), transfer.getAmount(), transfer.getCurrency().name(),
                transfer.getFailureReason(), transfer.getUpdatedAt());
    }
}
