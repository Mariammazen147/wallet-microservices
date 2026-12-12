package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.domain.Wallet;

import java.math.BigDecimal;
import java.time.Instant;

public record WalletResponse(Long id, Long userId, CurrencyCode currency, BigDecimal balance, Instant createdAt) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getUserId(), wallet.getCurrency(), wallet.getBalance(),
                wallet.getCreatedAt());
    }
}
