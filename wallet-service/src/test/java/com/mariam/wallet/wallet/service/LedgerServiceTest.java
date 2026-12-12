package com.mariam.wallet.wallet.service;

import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.domain.EntryDirection;
import com.mariam.wallet.wallet.domain.LedgerTransaction;
import com.mariam.wallet.wallet.domain.LedgerTransactionRepository;
import com.mariam.wallet.wallet.domain.SystemAccount;
import com.mariam.wallet.wallet.domain.TransactionType;
import com.mariam.wallet.wallet.domain.Wallet;
import com.mariam.wallet.wallet.domain.WalletType;
import com.mariam.wallet.wallet.error.InsufficientFundsException;
import com.mariam.wallet.wallet.error.ReferenceConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private LedgerTransactionRepository transactions;

    @InjectMocks
    private LedgerService ledger;

    private Wallet alice;
    private Wallet clearing;

    @BeforeEach
    void setUp() {
        alice = Wallet.forUser(1L, CurrencyCode.EGP);
        ReflectionTestUtils.setField(alice, "id", 10L);
        alice.credit(new BigDecimal("500.00"));

        clearing = systemWallet(20L, SystemAccount.TRANSFER_CLEARING);
        lenient().when(transactions.save(any(LedgerTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void postingCreatesOneDebitAndOneEqualCredit() {
        LedgerTransaction tx = ledger.post("TRF-1-DEBIT", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("200.00"));

        assertThat(tx.getEntries()).hasSize(2);
        assertThat(tx.total(EntryDirection.DEBIT)).isEqualByComparingTo("200.00");
        assertThat(tx.total(EntryDirection.CREDIT)).isEqualByComparingTo("200.00");
        assertThat(tx.getEntries()).anySatisfy(e -> {
            assertThat(e.getWalletId()).isEqualTo(10L);
            assertThat(e.getDirection()).isEqualTo(EntryDirection.DEBIT);
        });
        assertThat(alice.getBalance()).isEqualByComparingTo("300.00");
    }

    @Test
    void systemWalletCachedBalanceIsNotTouched() {
        ledger.post("TRF-1-DEBIT", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("200.00"));

        assertThat(clearing.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void insufficientFundsMovesNothing() {
        assertThatThrownBy(() -> ledger.post("WD-1", TransactionType.WITHDRAWAL, alice, clearing, new BigDecimal("500.01")))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(alice.getBalance()).isEqualByComparingTo("500.00");
        verify(transactions, never()).save(any());
    }

    @Test
    void sameReferenceIsNotPostedTwice() {
        LedgerTransaction first = ledger.post("TOPUP-U1-abc", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("100.00"));
        when(transactions.findByReference("TOPUP-U1-abc")).thenReturn(Optional.of(first));

        LedgerTransaction replay = ledger.post("TOPUP-U1-abc", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("100.00"));

        assertThat(replay).isSameAs(first);
        assertThat(alice.getBalance()).isEqualByComparingTo("400.00"); // debited once only
    }

    @Test
    void sameReferenceWithDifferentAmountIsAConflict() {
        LedgerTransaction first = ledger.post("REF-9", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("100.00"));
        when(transactions.findByReference("REF-9")).thenReturn(Optional.of(first));

        assertThatThrownBy(() -> ledger.post("REF-9", TransactionType.TRANSFER_DEBIT, alice, clearing, new BigDecimal("150.00")))
                .isInstanceOf(ReferenceConflictException.class);
    }

    private static Wallet systemWallet(Long id, SystemAccount account) {
        Wallet wallet = Wallet.forUser(null, CurrencyCode.EGP);
        ReflectionTestUtils.setField(wallet, "id", id);
        ReflectionTestUtils.setField(wallet, "type", WalletType.SYSTEM);
        ReflectionTestUtils.setField(wallet, "systemCode", account);
        return wallet;
    }
}
