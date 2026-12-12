package com.mariam.wallet.wallet.error;

import org.springframework.http.HttpStatus;

public class WalletNotFoundException extends BusinessException {

    public WalletNotFoundException(String description) {
        super(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Wallet not found: " + description);
    }
}
