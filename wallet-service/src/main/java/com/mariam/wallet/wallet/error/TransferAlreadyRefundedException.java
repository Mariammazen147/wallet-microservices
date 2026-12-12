package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class TransferAlreadyRefundedException extends BusinessException {

    public TransferAlreadyRefundedException(String transferId) {
        super(HttpStatus.CONFLICT, "TRANSFER_ALREADY_REFUNDED", "Transfer " + transferId + " was already refunded to the sender");
    }
}
