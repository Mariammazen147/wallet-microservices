package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.EntryDirection;
import com.mariam.wallet.wallet.domain.LedgerTransaction;
import com.mariam.wallet.wallet.domain.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record LedgerTransactionResponse(Long id, String reference, TransactionType type, BigDecimal amount,
                                        Instant createdAt, List<Entry> entries) {

    public record Entry(Long walletId, EntryDirection direction, BigDecimal amount) {
    }

    public static LedgerTransactionResponse from(LedgerTransaction tx) {
        List<Entry> entries = tx.getEntries().stream()
                .map(e -> new Entry(e.getWalletId(), e.getDirection(), e.getAmount()))
                .toList();
        return new LedgerTransactionResponse(tx.getId(), tx.getReference(), tx.getType(), tx.getAmount(),
                tx.getCreatedAt(), entries);
    }
}
