package com.mariam.wallet.wallet.config;

import com.mariam.wallet.wallet.api.dto.LedgerVerificationReport;
import com.mariam.wallet.wallet.service.LedgerVerificationService;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/** Shows up as "ledger" in /actuator/health: DOWN if the books do not balance. */
@Component
public class LedgerHealthIndicator implements HealthIndicator {

    private final LedgerVerificationService verificationService;

    public LedgerHealthIndicator(LedgerVerificationService verificationService) {
        this.verificationService = verificationService;
    }

    @Override
    public Health health() {
        LedgerVerificationReport report = verificationService.verify();
        Health.Builder builder = report.consistent() ? Health.up() : Health.down();
        return builder.withDetail("currencies", report.totals().size())
                .withDetail("mismatchedWallets", report.mismatches().size())
                .build();
    }
}
