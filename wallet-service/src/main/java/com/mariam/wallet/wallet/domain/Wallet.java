package com.mariam.wallet.wallet.domain;

import com.mariam.wallet.wallet.error.InsufficientFundsException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "wallets")
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private CurrencyCode currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WalletType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "system_code")
    private SystemAccount systemCode;

    /**
     * Cached balance, kept only for USER wallets so reads are cheap. The ledger entries are the
     * source of truth and LedgerVerificationService checks the two always agree.
     */
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = new BigDecimal("0.00");

    /**
     * Optimistic locking: Hibernate adds "WHERE version = ?" to every UPDATE. If two requests
     * change the same wallet at the same time, the second one fails instead of silently
     * overwriting the first one's balance (a "lost update").
     */
    @Version
    private Long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Wallet() {
        // for JPA
    }

    public static Wallet forUser(Long userId, CurrencyCode currency) {
        Wallet wallet = new Wallet();
        wallet.userId = userId;
        wallet.currency = currency;
        wallet.type = WalletType.USER;
        return wallet;
    }

    public boolean isUserWallet() {
        return type == WalletType.USER;
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    public void debit(BigDecimal amount) {
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(balance, amount);
        }
        balance = balance.subtract(amount);
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public CurrencyCode getCurrency() {
        return currency;
    }

    public WalletType getType() {
        return type;
    }

    public SystemAccount getSystemCode() {
        return systemCode;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
