package com.mariam.wallet.wallet.service;

import com.mariam.wallet.wallet.api.dto.LedgerTransactionResponse;
import com.mariam.wallet.wallet.api.dto.StatementResponse;
import com.mariam.wallet.wallet.api.dto.WalletResponse;
import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.domain.LedgerEntryRepository;
import com.mariam.wallet.wallet.domain.LedgerTransaction;
import com.mariam.wallet.wallet.domain.LedgerTransactionRepository;
import com.mariam.wallet.wallet.domain.SystemAccount;
import com.mariam.wallet.wallet.domain.TransactionType;
import com.mariam.wallet.wallet.domain.Wallet;
import com.mariam.wallet.wallet.domain.WalletRepository;
import com.mariam.wallet.wallet.error.ConcurrentUpdateException;
import com.mariam.wallet.wallet.error.TransferAlreadyCreditedException;
import com.mariam.wallet.wallet.error.TransferAlreadyRefundedException;
import com.mariam.wallet.wallet.error.TransferNotDebitedException;
import com.mariam.wallet.wallet.error.WalletAlreadyExistsException;
import com.mariam.wallet.wallet.error.WalletNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Use cases of the wallet service. Each money movement runs in its own transaction and is retried
 * a few times if optimistic locking detects a concurrent change to the same wallet.
 */
@Service
public class WalletService {

    static final int MAX_ATTEMPTS = 3;
    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final WalletRepository wallets;
    private final LedgerTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final LedgerService ledger;
    private final TransactionTemplate transactionTemplate;

    public WalletService(WalletRepository wallets, LedgerTransactionRepository transactions,
                         LedgerEntryRepository entries, LedgerService ledger, TransactionTemplate transactionTemplate) {
        this.wallets = wallets;
        this.transactions = transactions;
        this.entries = entries;
        this.ledger = ledger;
        this.transactionTemplate = transactionTemplate;
    }

    // ---- Customer operations -------------------------------------------------------------

    public WalletResponse createWallet(Long userId, CurrencyCode currency) {
        return inTransaction(() -> {
            if (wallets.findByUserIdAndCurrency(userId, currency).isPresent()) {
                throw new WalletAlreadyExistsException(currency);
            }
            return WalletResponse.from(wallets.save(Wallet.forUser(userId, currency)));
        });
    }

    public List<WalletResponse> listWallets(Long userId) {
        return inTransaction(() -> wallets.findByUserIdOrderByCurrency(userId).stream().map(WalletResponse::from).toList());
    }

    public WalletResponse getWallet(Long userId, CurrencyCode currency) {
        return inTransaction(() -> WalletResponse.from(userWallet(userId, currency)));
    }

    /** Money comes in from outside (bank card, cash-in outlet...): CASH is debited, the user is credited. */
    public WalletResponse topUp(Long userId, CurrencyCode currency, BigDecimal amount, String idempotencyKey) {
        String reference = customerReference("TOPUP", userId, idempotencyKey);
        return withRetry(() -> {
            Wallet wallet = userWallet(userId, currency);
            ledger.post(reference, TransactionType.TOP_UP, systemWallet(SystemAccount.CASH, currency), wallet, amount);
            return WalletResponse.from(wallet);
        });
    }

    /** Money goes out of the system: the user is debited, CASH is credited. */
    public WalletResponse withdraw(Long userId, CurrencyCode currency, BigDecimal amount, String idempotencyKey) {
        String reference = customerReference("WITHDRAW", userId, idempotencyKey);
        return withRetry(() -> {
            Wallet wallet = userWallet(userId, currency);
            ledger.post(reference, TransactionType.WITHDRAWAL, wallet, systemWallet(SystemAccount.CASH, currency), amount);
            return WalletResponse.from(wallet);
        });
    }

    public StatementResponse statement(Long userId, CurrencyCode currency, int limit) {
        return inTransaction(() -> {
            Wallet wallet = userWallet(userId, currency);
            BigDecimal ledgerBalance = entries.ledgerBalanceOf(wallet.getId());
            var lines = entries.findLatestForWallet(wallet.getId(), PageRequest.of(0, limit)).stream()
                    .map(StatementResponse.Line::from)
                    .toList();
            return new StatementResponse(WalletResponse.from(wallet), ledgerBalance,
                    ledgerBalance.compareTo(wallet.getBalance()) == 0, lines);
        });
    }

    // ---- Transfer steps, called by transfer-service ----------------------------------------
    // A transfer is two ledger transactions: sender -> CLEARING (debit) and CLEARING -> receiver
    // (credit). If the credit cannot happen, CLEARING -> sender (refund) undoes the debit.
    // Credit and refund share one "settlement" reference, so the database's unique constraint
    // guarantees a transfer is either credited or refunded, never both.

    public LedgerTransactionResponse debitForTransfer(String transferId, Long senderId, CurrencyCode currency, BigDecimal amount) {
        return withRetry(() -> {
            Wallet sender = userWallet(senderId, currency);
            Wallet clearing = systemWallet(SystemAccount.TRANSFER_CLEARING, currency);
            return LedgerTransactionResponse.from(
                    ledger.post(debitReference(transferId), TransactionType.TRANSFER_DEBIT, sender, clearing, amount));
        });
    }

    public LedgerTransactionResponse creditForTransfer(String transferId, Long receiverId, CurrencyCode currency, BigDecimal amount) {
        return withRetry(() -> {
            requireDebit(transferId, amount);
            transactions.findByReference(settlementReference(transferId))
                    .filter(t -> t.getType() == TransactionType.TRANSFER_REFUND)
                    .ifPresent(t -> {
                        throw new TransferAlreadyRefundedException(transferId);
                    });
            Wallet receiver = userWallet(receiverId, currency);
            Wallet clearing = systemWallet(SystemAccount.TRANSFER_CLEARING, currency);
            return LedgerTransactionResponse.from(
                    ledger.post(settlementReference(transferId), TransactionType.TRANSFER_CREDIT, clearing, receiver, amount));
        });
    }

    public LedgerTransactionResponse refundTransfer(String transferId, Long senderId, CurrencyCode currency, BigDecimal amount) {
        return withRetry(() -> {
            requireDebit(transferId, amount);
            transactions.findByReference(settlementReference(transferId))
                    .filter(t -> t.getType() == TransactionType.TRANSFER_CREDIT)
                    .ifPresent(t -> {
                        throw new TransferAlreadyCreditedException(transferId);
                    });
            Wallet sender = userWallet(senderId, currency);
            Wallet clearing = systemWallet(SystemAccount.TRANSFER_CLEARING, currency);
            return LedgerTransactionResponse.from(
                    ledger.post(settlementReference(transferId), TransactionType.TRANSFER_REFUND, clearing, sender, amount));
        });
    }

    // ---- Helpers ----------------------------------------------------------------------------

    private void requireDebit(String transferId, BigDecimal amount) {
        LedgerTransaction debit = transactions.findByReference(debitReference(transferId))
                .orElseThrow(() -> new TransferNotDebitedException(transferId));
        if (debit.getAmount().compareTo(amount) != 0) {
            throw new TransferNotDebitedException(transferId);
        }
    }

    private Wallet userWallet(Long userId, CurrencyCode currency) {
        return wallets.findByUserIdAndCurrency(userId, currency)
                .orElseThrow(() -> new WalletNotFoundException(currency + " wallet of user " + userId));
    }

    private Wallet systemWallet(SystemAccount account, CurrencyCode currency) {
        return wallets.findBySystemCodeAndCurrency(account, currency)
                .orElseThrow(() -> new IllegalStateException("System wallet " + account + "/" + currency + " is missing"));
    }

    private static String customerReference(String prefix, Long userId, String idempotencyKey) {
        return idempotencyKey == null || idempotencyKey.isBlank()
                ? prefix + "-" + UUID.randomUUID()
                : prefix + "-U" + userId + "-" + idempotencyKey;
    }

    static String debitReference(String transferId) {
        return "TRF-" + transferId + "-DEBIT";
    }

    static String settlementReference(String transferId) {
        return "TRF-" + transferId + "-SETTLEMENT";
    }

    private <T> T inTransaction(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    /**
     * Runs the work in a fresh transaction, retrying when:
     * - optimistic locking failed (another request updated the same wallet first), or
     * - a concurrent request inserted the same reference first (the retry then finds it and
     *   returns it as an idempotent replay).
     */
    private <T> T withRetry(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return inTransaction(work);
            } catch (OptimisticLockingFailureException | DataIntegrityViolationException e) {
                if (attempt == MAX_ATTEMPTS) {
                    log.warn("Giving up after {} attempts: {}", attempt, e.getMessage());
                    throw new ConcurrentUpdateException();
                }
                log.info("Concurrent update detected (attempt {}), retrying", attempt);
            }
        }
    }
}
