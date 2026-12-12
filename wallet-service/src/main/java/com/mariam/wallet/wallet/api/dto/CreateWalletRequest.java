package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.CurrencyCode;

/** Currency is optional and defaults to EGP. */
public record CreateWalletRequest(CurrencyCode currency) {

    public CurrencyCode currencyOrDefault() {
        return currency == null ? CurrencyCode.EGP : currency;
    }
}
