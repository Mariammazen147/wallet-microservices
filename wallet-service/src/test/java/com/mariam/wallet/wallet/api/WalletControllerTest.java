package com.mariam.wallet.wallet.api;

import com.mariam.wallet.wallet.api.dto.WalletResponse;
import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.error.InsufficientFundsException;
import com.mariam.wallet.wallet.service.LedgerVerificationService;
import com.mariam.wallet.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({WalletController.class, InternalTransferController.class})
class WalletControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private WalletService walletService;

    @MockitoBean
    private LedgerVerificationService verificationService;

    @Test
    void createWalletDefaultsToEgp() throws Exception {
        when(walletService.createWallet(5L, CurrencyCode.EGP))
                .thenReturn(new WalletResponse(1L, 5L, CurrencyCode.EGP, BigDecimal.ZERO, Instant.now()));

        mvc.perform(post("/api/wallets").header("X-User-Id", "5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("EGP"));
    }

    @Test
    void insufficientFundsReturns422WithErrorBody() throws Exception {
        when(walletService.withdraw(eq(5L), eq(CurrencyCode.EGP), any(), eq(null)))
                .thenThrow(new InsufficientFundsException(new BigDecimal("10.00"), new BigDecimal("50.00")));

        mvc.perform(post("/api/wallets/EGP/withdraw").header("X-User-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 50.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.message").value("Insufficient funds: available 10.00, requested 50.00"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void amountWithThreeDecimalsOrNegativeIsRejected() throws Exception {
        mvc.perform(post("/api/wallets/EGP/top-up").header("X-User-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 10.123}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount").exists());

        mvc.perform(post("/api/wallets/EGP/top-up").header("X-User-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": -5}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(walletService);
    }

    @Test
    void unknownCurrencyIsBadRequest() throws Exception {
        mvc.perform(get("/api/wallets/XYZ").header("X-User-Id", "5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void internalDebitValidatesBody() throws Exception {
        mvc.perform(post("/internal/transfers/abc/debit")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"EGP\",\"amount\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.userId").exists());
    }
}
