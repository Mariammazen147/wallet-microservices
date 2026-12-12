package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.config.TransferProperties;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.domain.TransferStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PendingTransferRecoveryTest {

    @Mock
    private TransferRepository transfers;
    @Mock
    private TransferSaga saga;

    @Test
    void rerunsSagaForTransfersStuckLongerThanThreshold() {
        Instant now = Instant.parse("2026-03-01T12:00:00Z");
        TransferProperties properties = new TransferProperties(ZoneId.of("Africa/Cairo"), Map.of(), Duration.ofMinutes(1));
        PendingTransferRecovery recovery = new PendingTransferRecovery(transfers, saga, properties,
                Clock.fixed(now, ZoneOffset.UTC));

        Transfer stuck = new Transfer("k", "h", 1L, 2L, CurrencyCode.EGP, BigDecimal.TEN, null, now.minusSeconds(300));
        Transfer stillStuck = new Transfer("k2", "h", 1L, 2L, CurrencyCode.EGP, BigDecimal.TEN, null, now.minusSeconds(300));
        when(transfers.findByStatusAndUpdatedAtBefore(eq(TransferStatus.PENDING), eq(now.minusSeconds(60)), any()))
                .thenReturn(List.of(stuck, stillStuck));
        when(saga.process(stuck)).thenAnswer(inv -> {
            stuck.complete(now);
            return stuck;
        });
        when(saga.process(stillStuck)).thenReturn(stillStuck);

        assertThat(recovery.recoverStuckTransfers()).isEqualTo(1);
        verify(saga).process(stillStuck);
    }
}
