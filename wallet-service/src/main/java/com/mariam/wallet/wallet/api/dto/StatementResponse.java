package com.mariam.wallet.wallet.api.dto;

import com.mariam.wallet.wallet.domain.EntryDirection;
import com.mariam.wallet.wallet.domain.LedgerEntry;
import com.mariam.wallet.wallet.domain.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * @param ledgerBalance       balance recomputed from all ledger entries of this wallet
 * @param balanceMatchesLedger true when the cached balance equals the ledger balance (it always should)
 */
public record StatementResponse(WalletResponse wallet, BigDecimal ledgerBalance, boolean balanceMatchesLedger,
                                List<Line> entries) {

    public record Line(String reference, TransactionType type, EntryDirection direction, BigDecimal amount,
                       Instant createdAt) {

        public static Line from(LedgerEntry entry) {
            return new Line(entry.getTransaction().getReference(), entry.getTransaction().getType(),
                    entry.getDirection(), entry.getAmount(), entry.getTransaction().getCreatedAt());
        }
    }
}
