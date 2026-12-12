package com.mariam.wallet.transfer.error;

import org.springframework.http.HttpStatus;

import java.util.UUID;

public class TransferNotFoundException extends BusinessException {

    public TransferNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND", "Transfer not found: " + id);
    }
}
