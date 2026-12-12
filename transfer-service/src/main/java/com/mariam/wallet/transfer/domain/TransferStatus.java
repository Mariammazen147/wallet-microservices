package com.mariam.wallet.transfer.domain;

public enum TransferStatus {
    /** Saved, money movement in progress (or waiting for the recovery job). */
    PENDING,
    /** Sender debited and receiver credited. Final. */
    COMPLETED,
    /** No money moved, or the debit was refunded. Final. */
    FAILED
}
