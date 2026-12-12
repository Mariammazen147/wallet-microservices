package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class ReferenceConflictException extends BusinessException {

    public ReferenceConflictException(String reference) {
        super(HttpStatus.CONFLICT, "REFERENCE_CONFLICT", "Reference " + reference + " was already used for a different operation");
    }
}
