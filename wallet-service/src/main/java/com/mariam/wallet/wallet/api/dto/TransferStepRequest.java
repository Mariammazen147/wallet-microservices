package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.CurrencyCode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Body of the internal transfer-step calls made by transfer-service. */
public record TransferStepRequest(
        @NotNull Long userId,
        @NotNull CurrencyCode currency,
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount) {
}
