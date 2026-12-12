package com.mariam.wallet.user.error;

import org.springframework.http.HttpStatus;

public class InvalidNationalIdException extends BusinessException {

    public InvalidNationalIdException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_NATIONAL_ID", message);
    }
}
