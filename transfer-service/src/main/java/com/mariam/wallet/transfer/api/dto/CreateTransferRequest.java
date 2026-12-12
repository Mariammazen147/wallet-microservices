package com.mariam.wallet.transfer.api.dto;

import com.mariam.wallet.transfer.domain.CurrencyCode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateTransferRequest(
        @NotNull @Positive Long receiverId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 7, fraction = 2) BigDecimal amount,
        CurrencyCode currency,
        @Size(max = 140) String note) {

    public CurrencyCode currencyOrDefault() {
        return currency == null ? CurrencyCode.EGP : currency;
    }
}
