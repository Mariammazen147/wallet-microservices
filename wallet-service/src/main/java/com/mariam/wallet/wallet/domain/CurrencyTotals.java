package com.mariam.wallet.wallet.domain;

import java.math.BigDecimal;

/** Sum of all debits and all credits posted in one currency (a "trial balance"). */
public record CurrencyTotals(CurrencyCode currency, BigDecimal totalDebits, BigDecimal totalCredits) {

    public boolean balanced() {
        return totalDebits.compareTo(totalCredits) == 0;
    }
}
