package com.mariam.wallet.wallet.service;

import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.domain.LedgerEntryRepository;
import com.mariam.wallet.wallet.domain.LedgerTransaction;
import com.mariam.wallet.wallet.domain.LedgerTransactionRepository;
import com.mariam.wallet.wallet.domain.SystemAccount;
import com.mariam.wallet.wallet.domain.TransactionType;
import com.mariam.wallet.wallet.domain.Wallet;
import com.mariam.wallet.wallet.domain.WalletRepository;
import com.mariam.wallet.wallet.error.ConcurrentUpdateException;
import com.mariam.wallet.wallet.error.TransferAlreadyCreditedException;
import com.mariam.wallet.wallet.error.TransferAlreadyRefundedException;
import com.mariam.wallet.wallet.error.TransferNotDebitedException;
import com.mariam.wallet.wallet.error.WalletAlreadyExistsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    private static final BigDecimal AMOUNT = new BigDecimal("100.00");

    @Mock
    private WalletRepository wallets;
    @Mock
    private LedgerTransactionRepository transactions;
    @Mock
    private LedgerEntryRepository entries;
    @Mock
    private LedgerService ledger;

    private WalletService service;
    private final Wallet userWallet = Wallet.forUser(1L, CurrencyCode.EGP);
    private final Wallet systemWallet = Wallet.forUser(null, CurrencyCode.EGP);

    @BeforeEach
    void setUp() {
        // A TransactionTemplate over a mock manager runs the callback without a real database
        TransactionTemplate template = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new WalletService(wallets, transactions, entries, ledger, template);
    }

    @Test
    void retriesWhenOptimisticLockFailsThenSucceeds() {
        stubWallets();
        when(ledger.post(anyString(), eq(TransactionType.TOP_UP), any(), any(), eq(AMOUNT)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Wallet.class, 1L))
                .thenReturn(new LedgerTransaction("ref", TransactionType.TOP_UP, AMOUNT));

        service.topUp(1L, CurrencyCode.EGP, AMOUNT, "key-1");

        verify(ledger, times(2)).post(eq("TOPUP-U1-key-1"), eq(TransactionType.TOP_UP), any(), any(), eq(AMOUNT));
    }

    @Test
    void givesUpAfterMaxAttempts() {
        stubWallets();
        when(ledger.post(anyString(), any(), any(), any(), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(Wallet.class, 1L));

        assertThatThrownBy(() -> service.withdraw(1L, CurrencyCode.EGP, AMOUNT, null))
                .isInstanceOf(ConcurrentUpdateException.class);
        verify(ledger, times(WalletService.MAX_ATTEMPTS)).post(anyString(), any(), any(), any(), any());
    }

    @Test
    void creditWithoutDebitIsRefused() {
        when(transactions.findByReference("TRF-t1-DEBIT")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.creditForTransfer("t1", 2L, CurrencyCode.EGP, AMOUNT))
                .isInstanceOf(TransferNotDebitedException.class);
        verify(ledger, never()).post(anyString(), any(), any(), any(), any());
    }

    @Test
    void refundAfterCreditIsRefused() {
        when(transactions.findByReference("TRF-t1-DEBIT"))
                .thenReturn(Optional.of(new LedgerTransaction("TRF-t1-DEBIT", TransactionType.TRANSFER_DEBIT, AMOUNT)));
        when(transactions.findByReference("TRF-t1-SETTLEMENT"))
                .thenReturn(Optional.of(new LedgerTransaction("TRF-t1-SETTLEMENT", TransactionType.TRANSFER_CREDIT, AMOUNT)));

        assertThatThrownBy(() -> service.refundTransfer("t1", 1L, CurrencyCode.EGP, AMOUNT))
                .isInstanceOf(TransferAlreadyCreditedException.class);
    }

    @Test
    void creditAfterRefundIsRefused() {
        when(transactions.findByReference("TRF-t1-DEBIT"))
                .thenReturn(Optional.of(new LedgerTransaction("TRF-t1-DEBIT", TransactionType.TRANSFER_DEBIT, AMOUNT)));
        when(transactions.findByReference("TRF-t1-SETTLEMENT"))
                .thenReturn(Optional.of(new LedgerTransaction("TRF-t1-SETTLEMENT", TransactionType.TRANSFER_REFUND, AMOUNT)));

        assertThatThrownBy(() -> service.creditForTransfer("t1", 2L, CurrencyCode.EGP, AMOUNT))
                .isInstanceOf(TransferAlreadyRefundedException.class);
    }

    @Test
    void creditUsesSettlementReferenceFromClearingToReceiver() {
        when(transactions.findByReference("TRF-t1-DEBIT"))
                .thenReturn(Optional.of(new LedgerTransaction("TRF-t1-DEBIT", TransactionType.TRANSFER_DEBIT, AMOUNT)));
        when(transactions.findByReference("TRF-t1-SETTLEMENT")).thenReturn(Optional.empty());
        when(wallets.findByUserIdAndCurrency(2L, CurrencyCode.EGP)).thenReturn(Optional.of(userWallet));
        when(wallets.findBySystemCodeAndCurrency(SystemAccount.TRANSFER_CLEARING, CurrencyCode.EGP))
                .thenReturn(Optional.of(systemWallet));
        when(ledger.post("TRF-t1-SETTLEMENT", TransactionType.TRANSFER_CREDIT, systemWallet, userWallet, AMOUNT))
                .thenReturn(new LedgerTransaction("TRF-t1-SETTLEMENT", TransactionType.TRANSFER_CREDIT, AMOUNT));

        assertThat(service.creditForTransfer("t1", 2L, CurrencyCode.EGP, AMOUNT).type())
                .isEqualTo(TransactionType.TRANSFER_CREDIT);
    }

    @Test
    void secondWalletInSameCurrencyIsRefused() {
        when(wallets.findByUserIdAndCurrency(1L, CurrencyCode.EGP)).thenReturn(Optional.of(userWallet));

        assertThatThrownBy(() -> service.createWallet(1L, CurrencyCode.EGP))
                .isInstanceOf(WalletAlreadyExistsException.class);
    }

    private void stubWallets() {
        when(wallets.findByUserIdAndCurrency(1L, CurrencyCode.EGP)).thenReturn(Optional.of(userWallet));
        when(wallets.findBySystemCodeAndCurrency(SystemAccount.CASH, CurrencyCode.EGP)).thenReturn(Optional.of(systemWallet));
    }
}
