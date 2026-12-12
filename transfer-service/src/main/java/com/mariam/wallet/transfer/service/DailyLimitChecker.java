package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.config.TransferProperties;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.domain.TransferStatus;
import com.mariam.wallet.transfer.error.DailyLimitExceededException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;

/**
 * Rejects a transfer if (sent today + this amount) would go over the user's daily limit.
 * "Today" starts at midnight Cairo time. PENDING transfers count, FAILED ones do not.
 */
@Component
public class DailyLimitChecker {

    private final TransferRepository transfers;
    private final TransferProperties properties;
    private final Clock clock;

    public DailyLimitChecker(TransferRepository transfers, TransferProperties properties, Clock clock) {
        this.transfers = transfers;
        this.properties = properties;
        this.clock = clock;
    }

    public void check(Long senderId, KycLevel kyc, CurrencyCode currency, BigDecimal amount) {
        BigDecimal limit = properties.dailyLimit(currency, kyc);
        Instant startOfDay = LocalDate.now(clock.withZone(properties.timezone()))
                .atStartOfDay(properties.timezone())
                .toInstant();
        BigDecimal usedToday = transfers.sumSentSince(senderId, currency,
                EnumSet.of(TransferStatus.PENDING, TransferStatus.COMPLETED), startOfDay);
        if (usedToday.add(amount).compareTo(limit) > 0) {
            throw new DailyLimitExceededException(limit, usedToday, currency.name());
        }
    }
}
