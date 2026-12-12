package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.client.WalletClient;
import com.mariam.wallet.transfer.client.WalletClientException;
import com.mariam.wallet.transfer.client.WalletUnavailableException;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.events.TransferEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Orchestrates the money movement of one transfer (an orchestrated saga):
 *
 * <pre>
 *   1. debit sender    (sender -> clearing)    fails? -> FAILED, nothing moved
 *   2. credit receiver (clearing -> receiver)  fails? -> 3. refund sender (compensation) -> FAILED
 *   success                                            -> COMPLETED
 * </pre>
 *
 * Every wallet call is idempotent per transfer id, so running this again for the same PENDING
 * transfer (e.g. from the recovery job after a crash) is always safe.
 */
@Component
public class TransferSaga {

    private static final Logger log = LoggerFactory.getLogger(TransferSaga.class);

    static final String WALLET_UNAVAILABLE = "WALLET_SERVICE_UNAVAILABLE";

    private final WalletClient walletClient;
    private final TransferRepository transfers;
    private final TransferEventPublisher publisher;
    private final Clock clock;

    public TransferSaga(WalletClient walletClient, TransferRepository transfers,
                        TransferEventPublisher publisher, Clock clock) {
        this.walletClient = walletClient;
        this.transfers = transfers;
        this.publisher = publisher;
        this.clock = clock;
    }

    public Transfer process(Transfer transfer) {
        // Step 1: debit
        try {
            walletClient.debit(transfer);
        } catch (WalletClientException e) {
            return fail(transfer, e.getCode()); // definite "no": nothing was moved
        } catch (WalletUnavailableException e) {
            return compensate(transfer, WALLET_UNAVAILABLE); // unknown: the debit might have happened
        }

        // Step 2: credit
        try {
            walletClient.credit(transfer);
            return complete(transfer);
        } catch (WalletClientException e) {
            if ("TRANSFER_ALREADY_REFUNDED".equals(e.getCode())) {
                return fail(transfer, "REFUNDED");
            }
            return compensate(transfer, e.getCode());
        } catch (WalletUnavailableException e) {
            return compensate(transfer, WALLET_UNAVAILABLE);
        }
    }

    /** Step 3 (compensation): give the sender their money back. */
    private Transfer compensate(Transfer transfer, String reason) {
        try {
            walletClient.refund(transfer);
            log.warn("Transfer {} refunded to sender, reason: {}", transfer.getId(), reason);
            return fail(transfer, reason);
        } catch (WalletClientException e) {
            return switch (e.getCode()) {
                // The earlier "unavailable" credit had actually succeeded: the transfer is done
                case "TRANSFER_ALREADY_CREDITED" -> complete(transfer);
                // The debit never happened, so there is nothing to give back
                case "TRANSFER_NOT_DEBITED" -> fail(transfer, reason);
                default -> leavePending(transfer, e);
            };
        } catch (WalletUnavailableException e) {
            return leavePending(transfer, e);
        }
    }

    private Transfer complete(Transfer transfer) {
        transfer.complete(clock.instant());
        Transfer saved = transfers.save(transfer);
        publisher.publish(saved);
        return saved;
    }

    private Transfer fail(Transfer transfer, String reason) {
        transfer.fail(reason, clock.instant());
        Transfer saved = transfers.save(transfer);
        publisher.publish(saved);
        return saved;
    }

    private Transfer leavePending(Transfer transfer, RuntimeException cause) {
        // Money may be sitting in the clearing account. The recovery job will retry the saga.
        log.error("Transfer {} left PENDING, will be retried by the recovery job: {}", transfer.getId(), cause.getMessage());
        return transfer;
    }
}
