package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class TransferAlreadyCreditedException extends BusinessException {

    public TransferAlreadyCreditedException(String transferId) {
        super(HttpStatus.CONFLICT, "TRANSFER_ALREADY_CREDITED", "Transfer " + transferId + " was already credited to the receiver");
    }
}
