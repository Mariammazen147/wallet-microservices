package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.api.dto.CreateTransferRequest;
import com.mariam.wallet.transfer.domain.CurrencyCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class RequestFingerprintTest {

    @Test
    void equivalentRequestsHaveTheSameFingerprint() {
        String a = RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100"), null, null));
        String b = RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100.00"), CurrencyCode.EGP, null));

        assertThat(a).isEqualTo(b).hasSize(64);
    }

    @Test
    void anyMeaningfulChangeGivesADifferentFingerprint() {
        String base = RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100"), CurrencyCode.EGP, null));

        assertThat(RequestFingerprint.of(new CreateTransferRequest(3L, new BigDecimal("100"), CurrencyCode.EGP, null))).isNotEqualTo(base);
        assertThat(RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100.01"), CurrencyCode.EGP, null))).isNotEqualTo(base);
        assertThat(RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100"), CurrencyCode.USD, null))).isNotEqualTo(base);
        assertThat(RequestFingerprint.of(new CreateTransferRequest(2L, new BigDecimal("100"), CurrencyCode.EGP, "gift"))).isNotEqualTo(base);
    }
}
