package com.mariam.wallet.transfer.domain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class TransferRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:00:00Z");

    @Autowired
    private TransferRepository transfers;

    @Test
    void idempotencyKeyIsUniquePerSender() {
        transfers.saveAndFlush(transfer("key-1", 1L, "10.00"));
        transfers.saveAndFlush(transfer("key-1", 3L, "10.00")); // other sender may use the same key

        assertThatThrownBy(() -> transfers.saveAndFlush(transfer("key-1", 1L, "20.00")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void dailySumCountsPendingAndCompletedButNotFailed() {
        Transfer completed = transfer("a", 1L, "100.00");
        completed.complete(NOW);
        Transfer failed = transfer("b", 1L, "500.00");
        failed.fail("INSUFFICIENT_FUNDS", NOW);
        Transfer pending = transfer("c", 1L, "25.50");
        transfers.saveAndFlush(completed);
        transfers.saveAndFlush(failed);
        transfers.saveAndFlush(pending);

        BigDecimal sum = transfers.sumSentSince(1L, CurrencyCode.EGP,
                EnumSet.of(TransferStatus.PENDING, TransferStatus.COMPLETED), NOW.minusSeconds(3600));

        assertThat(sum).isEqualByComparingTo("125.50");
        assertThat(transfers.sumSentSince(1L, CurrencyCode.EGP, EnumSet.of(TransferStatus.PENDING), NOW.plusSeconds(1)))
                .isEqualByComparingTo("0");
    }

    private static Transfer transfer(String key, Long sender, String amount) {
        return new Transfer(key, "hash", sender, 2L, CurrencyCode.EGP, new BigDecimal(amount), null, NOW);
    }
}
