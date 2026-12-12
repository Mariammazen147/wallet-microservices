package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.config.TransferProperties;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.domain.TransferStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Finishes transfers that got stuck in PENDING (service crashed mid-saga, or wallet-service was
 * down during compensation). Re-running the saga is safe because every wallet step is idempotent.
 */
@Component
public class PendingTransferRecovery {

    private static final Logger log = LoggerFactory.getLogger(PendingTransferRecovery.class);

    private final TransferRepository transfers;
    private final TransferSaga saga;
    private final TransferProperties properties;
    private final Clock clock;

    public PendingTransferRecovery(TransferRepository transfers, TransferSaga saga,
                                   TransferProperties properties, Clock clock) {
        this.transfers = transfers;
        this.saga = saga;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.transfer.recovery-interval:PT30S}")
    public int recoverStuckTransfers() {
        Instant cutoff = clock.instant().minus(properties.recoverAfter());
        List<Transfer> stuck = transfers.findByStatusAndUpdatedAtBefore(TransferStatus.PENDING, cutoff, PageRequest.of(0, 50));
        int finished = 0;
        for (Transfer transfer : stuck) {
            try {
                if (!saga.process(transfer).isPending()) {
                    finished++;
                }
            } catch (RuntimeException e) {
                // e.g. optimistic lock: another worker finished it first
                log.warn("Recovery of transfer {} failed: {}", transfer.getId(), e.getMessage());
            }
        }
        if (!stuck.isEmpty()) {
            log.info("Recovery job: {} stuck transfers, {} finished", stuck.size(), finished);
        }
        return finished;
    }
}
