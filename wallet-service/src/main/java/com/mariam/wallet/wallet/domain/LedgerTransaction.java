package com.mariam.wallet.wallet.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One business movement of money (a top-up, a withdrawal, one step of a transfer).
 * It is made of ledger entries whose debits and credits must add up to the same amount.
 * The unique {@code reference} makes posting idempotent: the same reference is never posted twice.
 */
@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.ALL)
    private List<LedgerEntry> entries = new ArrayList<>();

    protected LedgerTransaction() {
        // for JPA
    }

    public LedgerTransaction(String reference, TransactionType type, BigDecimal amount) {
        this.reference = reference;
        this.type = type;
        this.amount = amount;
    }

    public void addEntry(Long walletId, EntryDirection direction, BigDecimal entryAmount) {
        entries.add(new LedgerEntry(this, walletId, direction, entryAmount));
    }

    /** The double-entry rule: total debits must equal total credits (and the transaction amount). */
    public void assertBalanced() {
        BigDecimal debits = total(EntryDirection.DEBIT);
        BigDecimal credits = total(EntryDirection.CREDIT);
        if (debits.signum() <= 0 || debits.compareTo(credits) != 0 || debits.compareTo(amount) != 0) {
            throw new IllegalStateException("Unbalanced ledger transaction " + reference
                    + ": debits=" + debits + ", credits=" + credits + ", amount=" + amount);
        }
    }

    /** True if this already-posted transaction describes exactly the same movement (used for idempotent replays). */
    public boolean sameMovementAs(TransactionType otherType, BigDecimal otherAmount, Long fromWalletId, Long toWalletId) {
        return type == otherType
                && amount.compareTo(otherAmount) == 0
                && entries.stream().anyMatch(e -> e.getDirection() == EntryDirection.DEBIT && e.getWalletId().equals(fromWalletId))
                && entries.stream().anyMatch(e -> e.getDirection() == EntryDirection.CREDIT && e.getWalletId().equals(toWalletId));
    }

    public BigDecimal total(EntryDirection direction) {
        return entries.stream()
                .filter(e -> e.getDirection() == direction)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public TransactionType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<LedgerEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }
}
