package com.mariam.wallet.user.error;

import org.springframework.http.HttpStatus;

public class EmailAlreadyUsedException extends BusinessException {

    public EmailAlreadyUsedException(String email) {
        super(HttpStatus.CONFLICT, "EMAIL_ALREADY_USED", "Email is already registered: " + email);
    }
}
