package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.client.WalletClient;
import com.mariam.wallet.transfer.client.WalletClientException;
import com.mariam.wallet.transfer.client.WalletUnavailableException;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.domain.TransferStatus;
import com.mariam.wallet.transfer.events.TransferEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TransferSagaTest {

    @Mock
    private WalletClient walletClient;
    @Mock
    private TransferRepository transfers;
    @Mock
    private TransferEventPublisher publisher;

    private TransferSaga saga;
    private Transfer transfer;

    @BeforeEach
    void setUp() {
        saga = new TransferSaga(walletClient, transfers, publisher, Clock.systemUTC());
        transfer = new Transfer("key", "hash", 1L, 2L, CurrencyCode.EGP, new BigDecimal("100.00"), null, Instant.now());
        lenient().when(transfers.save(any(Transfer.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void happyPathDebitsThenCreditsAndPublishesCompleted() {
        Transfer result = saga.process(transfer);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        InOrder order = inOrder(walletClient, publisher);
        order.verify(walletClient).debit(transfer);
        order.verify(walletClient).credit(transfer);
        order.verify(publisher).publish(transfer);
        verify(walletClient, never()).refund(any());
    }

    @Test
    void insufficientFundsFailsWithoutCreditOrRefund() {
        doThrow(new WalletClientException(422, "INSUFFICIENT_FUNDS")).when(walletClient).debit(transfer);

        Transfer result = saga.process(transfer);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(result.getFailureReason()).isEqualTo("INSUFFICIENT_FUNDS");
        verify(walletClient, never()).credit(any());
        verify(walletClient, never()).refund(any());
        verify(publisher).publish(transfer);
    }

    @Test
    void failedCreditIsCompensatedByRefund() {
        doThrow(new WalletClientException(404, "WALLET_NOT_FOUND")).when(walletClient).credit(transfer);

        Transfer result = saga.process(transfer);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(result.getFailureReason()).isEqualTo("WALLET_NOT_FOUND");
        InOrder order = inOrder(walletClient);
        order.verify(walletClient).debit(transfer);
        order.verify(walletClient).credit(transfer);
        order.verify(walletClient).refund(transfer);
    }

    @Test
    void creditTimeoutThatActuallySucceededEndsCompleted() {
        doThrow(new WalletUnavailableException("credit", new RuntimeException("read timeout"))).when(walletClient).credit(transfer);
        doThrow(new WalletClientException(409, "TRANSFER_ALREADY_CREDITED")).when(walletClient).refund(transfer);

        assertThat(saga.process(transfer).getStatus()).isEqualTo(TransferStatus.COMPLETED);
    }

    @Test
    void debitTimeoutWithNoDebitEndsFailed() {
        doThrow(new WalletUnavailableException("debit", new RuntimeException("connection refused"))).when(walletClient).debit(transfer);
        doThrow(new WalletClientException(409, "TRANSFER_NOT_DEBITED")).when(walletClient).refund(transfer);

        Transfer result = saga.process(transfer);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(result.getFailureReason()).isEqualTo(TransferSaga.WALLET_UNAVAILABLE);
        verify(walletClient, never()).credit(any());
    }

    @Test
    void refundImpossibleRightNowLeavesTransferPendingForRecovery() {
        doThrow(new WalletClientException(404, "WALLET_NOT_FOUND")).when(walletClient).credit(transfer);
        doThrow(new WalletUnavailableException("refund", new RuntimeException("down"))).when(walletClient).refund(transfer);

        Transfer result = saga.process(transfer);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.PENDING);
        verifyNoInteractions(publisher);
        verify(transfers, never()).save(any());
    }
}
