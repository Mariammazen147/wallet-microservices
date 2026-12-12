package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.config.TransferProperties;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.error.DailyLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DailyLimitCheckerTest {

    @Mock
    private TransferRepository transfers;

    private DailyLimitChecker checker;

    @BeforeEach
    void setUp() {
        TransferProperties properties = new TransferProperties(ZoneId.of("Africa/Cairo"),
                Map.of(CurrencyCode.EGP, Map.of(KycLevel.UNVERIFIED, new BigDecimal("5000.0"), // YAML numbers may lose trailing zeros
                        KycLevel.VERIFIED, new BigDecimal("60000.00"))),
                Duration.ofMinutes(1));
        // 22:30 UTC on 15 Jan = 00:30 on 16 Jan in Cairo (UTC+2 in winter)
        Clock clock = Clock.fixed(Instant.parse("2026-01-15T22:30:00Z"), ZoneOffset.UTC);
        checker = new DailyLimitChecker(transfers, properties, clock);
    }

    @Test
    void amountThatExactlyReachesTheLimitIsAllowed() {
        when(transfers.sumSentSince(eq(1L), eq(CurrencyCode.EGP), any(), any())).thenReturn(new BigDecimal("4000.00"));

        assertThatCode(() -> checker.check(1L, KycLevel.UNVERIFIED, CurrencyCode.EGP, new BigDecimal("1000.00")))
                .doesNotThrowAnyException();
    }

    @Test
    void amountOverTheLimitIsRejected() {
        when(transfers.sumSentSince(eq(1L), eq(CurrencyCode.EGP), any(), any())).thenReturn(new BigDecimal("4000.00"));

        assertThatThrownBy(() -> checker.check(1L, KycLevel.UNVERIFIED, CurrencyCode.EGP, new BigDecimal("1000.01")))
                .isInstanceOf(DailyLimitExceededException.class)
                .hasMessage("Daily limit of 5000.00 EGP exceeded (already sent today: 4000.00 EGP)");
    }

    @Test
    void verifiedUsersGetTheHigherLimit() {
        when(transfers.sumSentSince(anyLong(), any(), any(), any())).thenReturn(new BigDecimal("4000.00"));

        assertThatCode(() -> checker.check(1L, KycLevel.VERIFIED, CurrencyCode.EGP, new BigDecimal("20000.00")))
                .doesNotThrowAnyException();
    }

    @Test
    void dayStartsAtMidnightCairoTime() {
        when(transfers.sumSentSince(anyLong(), any(), any(), any())).thenReturn(BigDecimal.ZERO);

        checker.check(1L, KycLevel.VERIFIED, CurrencyCode.EGP, BigDecimal.TEN);

        verify(transfers).sumSentSince(eq(1L), eq(CurrencyCode.EGP), any(), eq(Instant.parse("2026-01-15T22:00:00Z")));
    }

    @Test
    void missingLimitConfigurationFailsLoudly() {
        assertThatThrownBy(() -> checker.check(1L, KycLevel.VERIFIED, CurrencyCode.USD, BigDecimal.TEN))
                .isInstanceOf(IllegalStateException.class);
    }
}
