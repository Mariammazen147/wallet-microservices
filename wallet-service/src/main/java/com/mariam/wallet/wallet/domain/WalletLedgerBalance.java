package com.mariam.wallet.wallet.domain;

import java.math.BigDecimal;

/** A wallet's balance computed only from its ledger entries (credits minus debits). */
public record WalletLedgerBalance(Long walletId, BigDecimal balance) {
}
