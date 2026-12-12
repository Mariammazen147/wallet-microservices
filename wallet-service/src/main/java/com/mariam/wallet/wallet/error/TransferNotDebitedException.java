package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class TransferNotDebitedException extends BusinessException {

    public TransferNotDebitedException(String transferId) {
        super(HttpStatus.CONFLICT, "TRANSFER_NOT_DEBITED", "Transfer " + transferId + " has no matching debit");
    }
}
