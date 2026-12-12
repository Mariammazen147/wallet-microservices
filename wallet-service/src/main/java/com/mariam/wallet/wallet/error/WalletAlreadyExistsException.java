package com.mariam.wallet.wallet.error;

import com.mariam.wallet.wallet.domain.CurrencyCode;
import org.springframework.http.HttpStatus;

public class WalletAlreadyExistsException extends BusinessException {

    public WalletAlreadyExistsException(CurrencyCode currency) {
        super(HttpStatus.CONFLICT, "WALLET_ALREADY_EXISTS", "You already have a " + currency + " wallet");
    }
}
