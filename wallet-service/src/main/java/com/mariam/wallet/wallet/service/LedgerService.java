package com.mariam.wallet.wallet.service;

import com.mariam.wallet.wallet.domain.EntryDirection;
import com.mariam.wallet.wallet.domain.LedgerTransaction;
import com.mariam.wallet.wallet.domain.LedgerTransactionRepository;
import com.mariam.wallet.wallet.domain.TransactionType;
import com.mariam.wallet.wallet.domain.Wallet;
import com.mariam.wallet.wallet.error.ReferenceConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * The only place that moves money. Every posting is double-entry: one wallet is debited and
 * another is credited with the same amount, inside one database transaction.
 */
@Service
public class LedgerService {

    private final LedgerTransactionRepository transactions;

    public LedgerService(LedgerTransactionRepository transactions) {
        this.transactions = transactions;
    }

    /**
     * Moves {@code amount} from one wallet to another. Idempotent: posting the same reference again
     * returns the original transaction instead of moving the money twice.
     * Must run inside the caller's transaction so the balance updates and entries commit together.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LedgerTransaction post(String reference, TransactionType type, Wallet from, Wallet to, BigDecimal amount) {
        Optional<LedgerTransaction> existing = transactions.findByReference(reference);
        if (existing.isPresent()) {
            LedgerTransaction posted = existing.get();
            if (!posted.sameMovementAs(type, amount, from.getId(), to.getId())) {
                throw new ReferenceConflictException(reference);
            }
            return posted;
        }

        LedgerTransaction transaction = new LedgerTransaction(reference, type, amount);
        transaction.addEntry(from.getId(), EntryDirection.DEBIT, amount);
        transaction.addEntry(to.getId(), EntryDirection.CREDIT, amount);
        transaction.assertBalanced();

        // System wallets have no cached balance: they are touched by every operation, so updating one
        // row for them would make every request fight over the same version number ("hot account").
        if (from.isUserWallet()) {
            from.debit(amount); // throws InsufficientFundsException, rolling everything back
        }
        if (to.isUserWallet()) {
            to.credit(amount);
        }
        return transactions.save(transaction);
    }
}
