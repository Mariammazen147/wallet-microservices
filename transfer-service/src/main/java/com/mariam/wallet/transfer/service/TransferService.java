package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.api.dto.CreateTransferRequest;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.domain.TransferRepository;
import com.mariam.wallet.transfer.error.IdempotencyKeyReusedException;
import com.mariam.wallet.transfer.error.SelfTransferException;
import com.mariam.wallet.transfer.error.TransferNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {

    private final TransferRepository transfers;
    private final DailyLimitChecker limitChecker;
    private final TransferSaga saga;
    private final Clock clock;

    public TransferService(TransferRepository transfers, DailyLimitChecker limitChecker, TransferSaga saga, Clock clock) {
        this.transfers = transfers;
        this.limitChecker = limitChecker;
        this.saga = saga;
        this.clock = clock;
    }

    /**
     * Creates and executes a transfer. Same Idempotency-Key + same body returns the stored transfer
     * (replayed = true) without touching any money. Same key + different body is rejected.
     */
    public TransferResult createTransfer(Long senderId, KycLevel kyc, String idempotencyKey, CreateTransferRequest request) {
        String fingerprint = RequestFingerprint.of(request);

        Optional<Transfer> existing = transfers.findBySenderIdAndIdempotencyKey(senderId, idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), fingerprint);
        }

        if (request.receiverId().equals(senderId)) {
            throw new SelfTransferException();
        }
        limitChecker.check(senderId, kyc, request.currencyOrDefault(), request.amount());

        Transfer transfer = new Transfer(idempotencyKey, fingerprint, senderId, request.receiverId(),
                request.currencyOrDefault(), request.amount(), request.note(), clock.instant());
        try {
            transfer = transfers.saveAndFlush(transfer);
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same key arrived at the same time; the unique constraint let only one in.
            Transfer winner = transfers.findBySenderIdAndIdempotencyKey(senderId, idempotencyKey).orElseThrow(() -> e);
            return replay(winner, fingerprint);
        }
        return new TransferResult(saga.process(transfer), false);
    }

    public Transfer getTransfer(Long userId, UUID transferId) {
        return transfers.findById(transferId)
                // Other users' transfers look exactly like missing ones
                .filter(t -> t.getSenderId().equals(userId) || t.getReceiverId().equals(userId))
                .orElseThrow(() -> new TransferNotFoundException(transferId));
    }

    public List<Transfer> listTransfers(Long userId, int limit) {
        return transfers.findForUser(userId, PageRequest.of(0, limit));
    }

    private TransferResult replay(Transfer stored, String fingerprint) {
        if (!stored.getRequestHash().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException(stored.getIdempotencyKey());
        }
        return new TransferResult(stored, true);
    }

    public record TransferResult(Transfer transfer, boolean replayed) {
    }
}
