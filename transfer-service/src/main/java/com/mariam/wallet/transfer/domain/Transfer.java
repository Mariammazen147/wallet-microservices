package com.mariam.wallet.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    private UUID id;

    /** Client-chosen key; unique per sender. Retrying with the same key never creates a second transfer. */
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    /** SHA-256 of the request body, to detect the same key being reused for a different request. */
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    @Column(name = "receiver_id", nullable = false)
    private Long receiverId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private CurrencyCode currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(length = 140)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransferStatus status = TransferStatus.PENDING;

    @Column(name = "failure_reason", length = 60)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Stops two workers (request thread and recovery job) from finishing the same transfer twice. */
    @Version
    private Long version;

    protected Transfer() {
        // for JPA
    }

    public Transfer(String idempotencyKey, String requestHash, Long senderId, Long receiverId,
                    CurrencyCode currency, BigDecimal amount, String note, Instant now) {
        this.id = UUID.randomUUID();
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.currency = currency;
        this.amount = amount;
        this.note = note;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void complete(Instant now) {
        requirePending();
        status = TransferStatus.COMPLETED;
        updatedAt = now;
    }

    public void fail(String reason, Instant now) {
        requirePending();
        status = TransferStatus.FAILED;
        failureReason = reason;
        updatedAt = now;
    }

    public boolean isPending() {
        return status == TransferStatus.PENDING;
    }

    private void requirePending() {
        if (!isPending()) {
            throw new IllegalStateException("Transfer " + id + " is already " + status);
        }
    }

    public UUID getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Long getSenderId() {
        return senderId;
    }

    public Long getReceiverId() {
        return receiverId;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getNote() {
        return note;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
