package com.mariam.wallet.transfer.config;

import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.KycLevel;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;

/**
 * @param timezone     the "day" for daily limits starts at midnight in this zone (Africa/Cairo)
 * @param dailyLimits  per currency and KYC level, the maximum a user can send per day
 * @param recoverAfter PENDING transfers older than this are picked up by the recovery job
 */
@ConfigurationProperties(prefix = "app.transfer")
public record TransferProperties(ZoneId timezone,
                                 Map<CurrencyCode, Map<KycLevel, BigDecimal>> dailyLimits,
                                 Duration recoverAfter) {

    public BigDecimal dailyLimit(CurrencyCode currency, KycLevel kyc) {
        Map<KycLevel, BigDecimal> perKyc = dailyLimits.get(currency);
        if (perKyc == null || !perKyc.containsKey(kyc)) {
            throw new IllegalStateException("No daily limit configured for " + currency + "/" + kyc);
        }
        return perKyc.get(kyc);
    }
}
