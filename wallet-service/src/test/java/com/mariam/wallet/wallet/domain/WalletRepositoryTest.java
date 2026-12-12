package com.mariam.wallet.wallet.domain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Uses the real Flyway schema on H2. Not transactional, so each save() commits like in production. */
@DataJpaTest
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WalletRepositoryTest {

    @Autowired
    private WalletRepository wallets;

    @Test
    void staleCopyCannotOverwriteANewerBalance() {
        Wallet saved = wallets.save(Wallet.forUser(1001L, CurrencyCode.EGP));

        Wallet requestA = wallets.findById(saved.getId()).orElseThrow();
        Wallet requestB = wallets.findById(saved.getId()).orElseThrow();

        requestA.credit(new BigDecimal("100.00"));
        wallets.save(requestA); // version 0 -> 1

        requestB.credit(new BigDecimal("50.00")); // still thinks version is 0
        assertThatThrownBy(() -> wallets.save(requestB))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        assertThat(wallets.findById(saved.getId()).orElseThrow().getBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void systemWalletsAreSeededByMigration() {
        assertThat(wallets.findBySystemCodeAndCurrency(SystemAccount.CASH, CurrencyCode.EGP)).isPresent();
        assertThat(wallets.findBySystemCodeAndCurrency(SystemAccount.TRANSFER_CLEARING, CurrencyCode.USD)).isPresent();
    }

    @Test
    void oneWalletPerUserAndCurrency() {
        wallets.save(Wallet.forUser(1002L, CurrencyCode.EGP));

        assertThatThrownBy(() -> wallets.save(Wallet.forUser(1002L, CurrencyCode.EGP)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRefusesNegativeUserBalance() {
        Wallet wallet = Wallet.forUser(1003L, CurrencyCode.EGP);
        wallet.credit(new BigDecimal("-1.00")); // bypasses the debit() check on purpose

        assertThatThrownBy(() -> wallets.save(wallet)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
