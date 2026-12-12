CREATE TABLE transfers (
    id              UUID PRIMARY KEY,
    idempotency_key VARCHAR(64)    NOT NULL,
    request_hash    VARCHAR(64)    NOT NULL,
    sender_id       BIGINT         NOT NULL,
    receiver_id     BIGINT         NOT NULL,
    currency        VARCHAR(3)     NOT NULL,
    amount          NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    note            VARCHAR(140),
    status          VARCHAR(10)    NOT NULL,
    failure_reason  VARCHAR(60),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    version         BIGINT         NOT NULL DEFAULT 0,
    -- The heart of idempotency: one key per sender can only ever create one transfer
    CONSTRAINT uk_transfers_sender_key UNIQUE (sender_id, idempotency_key),
    CONSTRAINT ck_transfers_not_self CHECK (sender_id <> receiver_id)
);

-- Daily limit query: sum of a sender's transfers since midnight
CREATE INDEX ix_transfers_sender_created ON transfers (sender_id, created_at);
-- Recovery job: find stuck PENDING transfers
CREATE INDEX ix_transfers_status_updated ON transfers (status, updated_at);
-- Transfer history for receivers
CREATE INDEX ix_transfers_receiver_created ON transfers (receiver_id, created_at);
