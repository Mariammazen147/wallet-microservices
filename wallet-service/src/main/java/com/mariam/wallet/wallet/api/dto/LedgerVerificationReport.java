package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.CurrencyTotals;

import java.math.BigDecimal;
import java.util.List;

public record LedgerVerificationReport(boolean consistent, List<CurrencyTotals> totals, List<Mismatch> mismatches) {

    public record Mismatch(Long walletId, BigDecimal cachedBalance, BigDecimal ledgerBalance) {
    }
}
