package com.mariam.wallet.transfer.error;

import org.springframework.http.HttpStatus;

public class SelfTransferException extends BusinessException {

    public SelfTransferException() {
        super(HttpStatus.BAD_REQUEST, "SELF_TRANSFER", "You cannot send money to yourself");
    }
}
