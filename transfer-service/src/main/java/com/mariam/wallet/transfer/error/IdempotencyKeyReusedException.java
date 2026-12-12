package com.mariam.wallet.transfer.error;

import org.springframework.http.HttpStatus;

public class IdempotencyKeyReusedException extends BusinessException {

    public IdempotencyKeyReusedException(String key) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUSED", "Idempotency-Key " + key + " was already used with a different request body");
    }
}
