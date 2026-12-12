package com.mariam.wallet.wallet;

import com.mariam.wallet.wallet.api.dto.LedgerVerificationReport;
import com.mariam.wallet.wallet.api.dto.StatementResponse;
import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.error.ConcurrentUpdateException;
import com.mariam.wallet.wallet.error.InsufficientFundsException;
import com.mariam.wallet.wallet.error.TransferAlreadyCreditedException;
import com.mariam.wallet.wallet.error.WalletNotFoundException;
import com.mariam.wallet.wallet.service.LedgerVerificationService;
import com.mariam.wallet.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real Spring context, real transactions, H2 database. Each test uses its own user ids. */
@SpringBootTest
@ActiveProfiles("test")
class WalletServiceIntegrationTest {

    @Autowired
    private WalletService walletService;

    @Autowired
    private LedgerVerificationService verificationService;

    @Test
    void topUpWithdrawAndStatementKeepTheBooksBalanced() {
        walletService.createWallet(1L, CurrencyCode.EGP);
        walletService.topUp(1L, CurrencyCode.EGP, new BigDecimal("1000.00"), null);
        walletService.withdraw(1L, CurrencyCode.EGP, new BigDecimal("250.50"), null);

        assertThatThrownBy(() -> walletService.withdraw(1L, CurrencyCode.EGP, new BigDecimal("10000.00"), null))
                .isInstanceOf(InsufficientFundsException.class);

        StatementResponse statement = walletService.statement(1L, CurrencyCode.EGP, 10);
        assertThat(statement.wallet().balance()).isEqualByComparingTo("749.50");
        assertThat(statement.ledgerBalance()).isEqualByComparingTo("749.50");
        assertThat(statement.balanceMatchesLedger()).isTrue();
        assertThat(statement.entries()).hasSize(2);
        assertThat(verificationService.verify().consistent()).isTrue();
    }

    @Test
    void topUpWithSameIdempotencyKeyIsAppliedOnce() {
        walletService.createWallet(2L, CurrencyCode.EGP);
        walletService.topUp(2L, CurrencyCode.EGP, new BigDecimal("100.00"), "same-key");
        walletService.topUp(2L, CurrencyCode.EGP, new BigDecimal("100.00"), "same-key");

        assertThat(walletService.getWallet(2L, CurrencyCode.EGP).balance()).isEqualByComparingTo("100.00");
    }

    @Test
    void transferDebitCreditAndSettlementRules() {
        walletService.createWallet(3L, CurrencyCode.EGP);
        walletService.createWallet(4L, CurrencyCode.EGP);
        walletService.topUp(3L, CurrencyCode.EGP, new BigDecimal("500.00"), null);
        BigDecimal amount = new BigDecimal("120.00");

        walletService.debitForTransfer("t-100", 3L, CurrencyCode.EGP, amount);
        walletService.debitForTransfer("t-100", 3L, CurrencyCode.EGP, amount); // retry: no double charge
        walletService.creditForTransfer("t-100", 4L, CurrencyCode.EGP, amount);
        walletService.creditForTransfer("t-100", 4L, CurrencyCode.EGP, amount); // retry: no double credit

        assertThat(walletService.getWallet(3L, CurrencyCode.EGP).balance()).isEqualByComparingTo("380.00");
        assertThat(walletService.getWallet(4L, CurrencyCode.EGP).balance()).isEqualByComparingTo("120.00");
        // Once credited, a refund is impossible: the money can never exist twice
        assertThatThrownBy(() -> walletService.refundTransfer("t-100", 3L, CurrencyCode.EGP, amount))
                .isInstanceOf(TransferAlreadyCreditedException.class);
        assertThat(verificationService.verify().consistent()).isTrue();
    }

    @Test
    void failedCreditIsCompensatedByRefund() {
        walletService.createWallet(5L, CurrencyCode.EGP);
        walletService.topUp(5L, CurrencyCode.EGP, new BigDecimal("300.00"), null);
        BigDecimal amount = new BigDecimal("100.00");

        walletService.debitForTransfer("t-200", 5L, CurrencyCode.EGP, amount);
        // receiver 6 has no EGP wallet, so the credit step fails
        assertThatThrownBy(() -> walletService.creditForTransfer("t-200", 6L, CurrencyCode.EGP, amount))
                .isInstanceOf(WalletNotFoundException.class);
        walletService.refundTransfer("t-200", 5L, CurrencyCode.EGP, amount);

        assertThat(walletService.getWallet(5L, CurrencyCode.EGP).balance()).isEqualByComparingTo("300.00");
        LedgerVerificationReport report = verificationService.verify();
        assertThat(report.consistent()).isTrue();
        assertThat(report.mismatches()).isEmpty();
    }

    @Test
    void concurrentTopUpsNeverLoseAnUpdate() throws Exception {
        walletService.createWallet(7L, CurrencyCode.EGP);
        int requests = 8;
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            tasks.add(() -> {
                try {
                    walletService.topUp(7L, CurrencyCode.EGP, new BigDecimal("10.00"), null);
                    return true;
                } catch (ConcurrentUpdateException e) {
                    return false; // client would get 409 and could retry
                }
            });
        }
        int succeeded = 0;
        for (Future<Boolean> result : pool.invokeAll(tasks)) {
            if (result.get()) {
                succeeded++;
            }
        }
        pool.shutdown();

        // Every successful request is reflected exactly once in the balance
        assertThat(walletService.getWallet(7L, CurrencyCode.EGP).balance())
                .isEqualByComparingTo(new BigDecimal("10.00").multiply(BigDecimal.valueOf(succeeded)));
        assertThat(succeeded).isPositive();
        assertThat(verificationService.verify().consistent()).isTrue();
    }
}
