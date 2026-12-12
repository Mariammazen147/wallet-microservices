package com.mariam.wallet.transfer.api.dto;

import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID id, Long senderId, Long receiverId, BigDecimal amount, CurrencyCode currency,
                               String note, TransferStatus status, String failureReason,
                               Instant createdAt, Instant updatedAt) {

    public static TransferResponse from(Transfer t) {
        return new TransferResponse(t.getId(), t.getSenderId(), t.getReceiverId(), t.getAmount(), t.getCurrency(),
                t.getNote(), t.getStatus(), t.getFailureReason(), t.getCreatedAt(), t.getUpdatedAt());
    }
}
