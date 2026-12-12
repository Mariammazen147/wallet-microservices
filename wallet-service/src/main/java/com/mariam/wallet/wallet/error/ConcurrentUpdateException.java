package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class ConcurrentUpdateException extends BusinessException {

    public ConcurrentUpdateException() {
        super(HttpStatus.CONFLICT, "CONCURRENT_UPDATE", "The wallet was changed by another request, please retry");
    }
}
