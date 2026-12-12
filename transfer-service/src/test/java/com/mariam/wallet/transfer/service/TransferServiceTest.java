package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.api.dto.CreateTransferRequest;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.error.DailyLimitExceededException;
import com.mariam.wallet.transfer.error.IdempotencyKeyReusedException;
import com.mariam.wallet.transfer.error.SelfTransferException;
import com.mariam.wallet.transfer.service.TransferService.TransferResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final Long SENDER = 1L;
    private static final CreateTransferRequest REQUEST =
            new CreateTransferRequest(2L, new BigDecimal("150.00"), CurrencyCode.EGP, "rent");

    @Mock
    private TransferRepository transfers;
    @Mock
    private DailyLimitChecker limitChecker;
    @Mock
    private TransferSaga saga;

    private TransferService service;

    @BeforeEach
    void setUp() {
        service = new TransferService(transfers, limitChecker, saga, Clock.systemUTC());
    }

    @Test
    void newKeyCreatesPendingTransferAndRunsSaga() {
        when(transfers.findBySenderIdAndIdempotencyKey(SENDER, "key-1")).thenReturn(Optional.empty());
        when(transfers.saveAndFlush(any(Transfer.class))).thenAnswer(inv -> inv.getArgument(0));
        when(saga.process(any(Transfer.class))).thenAnswer(inv -> inv.getArgument(0));

        TransferResult result = service.createTransfer(SENDER, KycLevel.VERIFIED, "key-1", REQUEST);

        assertThat(result.replayed()).isFalse();
        assertThat(result.transfer().getSenderId()).isEqualTo(SENDER);
        assertThat(result.transfer().getAmount()).isEqualByComparingTo("150.00");
        verify(limitChecker).check(SENDER, KycLevel.VERIFIED, CurrencyCode.EGP, new BigDecimal("150.00"));
        verify(saga).process(result.transfer());
    }

    @Test
    void sameKeyAndSameBodyReturnsStoredTransferWithoutChargingAgain() {
        Transfer stored = storedTransfer("key-1", REQUEST);
        when(transfers.findBySenderIdAndIdempotencyKey(SENDER, "key-1")).thenReturn(Optional.of(stored));

        // 150 vs 150.00 must be treated as the same request
        CreateTransferRequest sameRequest = new CreateTransferRequest(2L, new BigDecimal("150"), CurrencyCode.EGP, "rent");
        TransferResult result = service.createTransfer(SENDER, KycLevel.VERIFIED, "key-1", sameRequest);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transfer()).isSameAs(stored);
        verifyNoInteractions(saga, limitChecker);
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        when(transfers.findBySenderIdAndIdempotencyKey(SENDER, "key-1")).thenReturn(Optional.of(storedTransfer("key-1", REQUEST)));

        CreateTransferRequest different = new CreateTransferRequest(2L, new BigDecimal("999.00"), CurrencyCode.EGP, "rent");

        assertThatThrownBy(() -> service.createTransfer(SENDER, KycLevel.VERIFIED, "key-1", different))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        verifyNoInteractions(saga);
    }

    @Test
    void concurrentDuplicateIsResolvedByUniqueConstraint() {
        Transfer winner = storedTransfer("key-1", REQUEST);
        when(transfers.findBySenderIdAndIdempotencyKey(SENDER, "key-1"))
                .thenReturn(Optional.empty())       // both requests see "no transfer yet"
                .thenReturn(Optional.of(winner));   // after losing the insert race
        when(transfers.saveAndFlush(any(Transfer.class))).thenThrow(new DataIntegrityViolationException("duplicate key"));

        TransferResult result = service.createTransfer(SENDER, KycLevel.VERIFIED, "key-1", REQUEST);

        assertThat(result.replayed()).isTrue();
        assertThat(result.transfer()).isSameAs(winner);
        verifyNoInteractions(saga);
    }

    @Test
    void sendingToYourselfIsRejected() {
        when(transfers.findBySenderIdAndIdempotencyKey(2L, "key-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createTransfer(2L, KycLevel.VERIFIED, "key-1", REQUEST))
                .isInstanceOf(SelfTransferException.class);
    }

    @Test
    void dailyLimitExceededCreatesNothing() {
        when(transfers.findBySenderIdAndIdempotencyKey(SENDER, "key-1")).thenReturn(Optional.empty());
        doThrow(new DailyLimitExceededException(new BigDecimal("5000"), new BigDecimal("4900"), "EGP"))
                .when(limitChecker).check(any(), any(), any(), any());

        assertThatThrownBy(() -> service.createTransfer(SENDER, KycLevel.UNVERIFIED, "key-1", REQUEST))
                .isInstanceOf(DailyLimitExceededException.class);
        verify(transfers, never()).saveAndFlush(any());
        verifyNoInteractions(saga);
    }

    private static Transfer storedTransfer(String key, CreateTransferRequest request) {
        return new Transfer(key, RequestFingerprint.of(request), SENDER, request.receiverId(),
                request.currencyOrDefault(), request.amount(), request.note(), Instant.now());
    }
}
