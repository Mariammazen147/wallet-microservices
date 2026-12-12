package com.mariam.wallet.wallet.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LedgerTransactionTest {

    @Test
    void balancedTransactionPasses() {
        LedgerTransaction tx = new LedgerTransaction("REF-1", TransactionType.TOP_UP, new BigDecimal("100.00"));
        tx.addEntry(1L, EntryDirection.DEBIT, new BigDecimal("100.00"));
        tx.addEntry(2L, EntryDirection.CREDIT, new BigDecimal("100"));

        assertThatCode(tx::assertBalanced).doesNotThrowAnyException();
        assertThat(tx.total(EntryDirection.DEBIT)).isEqualByComparingTo(tx.total(EntryDirection.CREDIT));
    }

    @Test
    void debitsNotEqualToCreditsIsRejected() {
        LedgerTransaction tx = new LedgerTransaction("REF-2", TransactionType.TOP_UP, new BigDecimal("100.00"));
        tx.addEntry(1L, EntryDirection.DEBIT, new BigDecimal("100.00"));
        tx.addEntry(2L, EntryDirection.CREDIT, new BigDecimal("99.99"));

        assertThatThrownBy(tx::assertBalanced).isInstanceOf(IllegalStateException.class).hasMessageContaining("Unbalanced");
    }

    @Test
    void entriesNotMatchingTransactionAmountAreRejected() {
        LedgerTransaction tx = new LedgerTransaction("REF-3", TransactionType.TOP_UP, new BigDecimal("50.00"));
        tx.addEntry(1L, EntryDirection.DEBIT, new BigDecimal("100.00"));
        tx.addEntry(2L, EntryDirection.CREDIT, new BigDecimal("100.00"));

        assertThatThrownBy(tx::assertBalanced).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void walletDebitBelowZeroIsRefused() {
        Wallet wallet = Wallet.forUser(1L, CurrencyCode.EGP);
        wallet.credit(new BigDecimal("10.00"));

        assertThatThrownBy(() -> wallet.debit(new BigDecimal("10.01")))
                .hasMessageContaining("Insufficient funds");
        assertThat(wallet.getBalance()).isEqualByComparingTo("10.00");
    }
}
