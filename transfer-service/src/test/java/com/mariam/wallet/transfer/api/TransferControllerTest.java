package com.mariam.wallet.transfer.api;

import com.mariam.wallet.transfer.domain.CurrencyCode;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.domain.Transfer;
import com.mariam.wallet.transfer.error.DailyLimitExceededException;
import com.mariam.wallet.transfer.error.IdempotencyKeyReusedException;
import com.mariam.wallet.transfer.service.TransferService;
import com.mariam.wallet.transfer.service.TransferService.TransferResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TransferController.class)
class TransferControllerTest {

    private static final String BODY = "{\"receiverId\":2,\"amount\":100.00,\"currency\":\"EGP\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TransferService transferService;

    private final Transfer transfer =
            new Transfer("key-1", "hash", 1L, 2L, CurrencyCode.EGP, new BigDecimal("100.00"), null, Instant.now());

    @Test
    void newTransferReturns201() throws Exception {
        when(transferService.createTransfer(eq(1L), eq(KycLevel.VERIFIED), eq("key-1"), any()))
                .thenReturn(new TransferResult(transfer, false));

        mvc.perform(transferRequest("key-1").header("X-User-Kyc", "VERIFIED"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.id").value(transfer.getId().toString()));
    }

    @Test
    void replayReturns200WithSameTransfer() throws Exception {
        when(transferService.createTransfer(eq(1L), eq(KycLevel.UNVERIFIED), eq("key-1"), any()))
                .thenReturn(new TransferResult(transfer, true));

        mvc.perform(transferRequest("key-1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(transfer.getId().toString()));
    }

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        mvc.perform(post("/api/transfers").header("X-User-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_HEADER"));
        verifyNoInteractions(transferService);
    }

    @Test
    void malformedIdempotencyKeyIsRejected() throws Exception {
        mvc.perform(transferRequest("has spaces!"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.idempotencyKey").exists());
        verifyNoInteractions(transferService);
    }

    @Test
    void invalidAmountIsRejected() throws Exception {
        mvc.perform(post("/api/transfers").header("X-User-Id", "1").header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"receiverId\":2,\"amount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount").exists());
    }

    @Test
    void businessErrorsUseTheCommonErrorFormat() throws Exception {
        when(transferService.createTransfer(any(), any(), eq("over"), any()))
                .thenThrow(new DailyLimitExceededException(new BigDecimal("5000.00"), new BigDecimal("4950.00"), "EGP"));
        when(transferService.createTransfer(any(), any(), eq("reused"), any()))
                .thenThrow(new IdempotencyKeyReusedException("reused"));

        mvc.perform(transferRequest("over"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
        mvc.perform(transferRequest("reused"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    private MockHttpServletRequestBuilder transferRequest(String key) {
        return post("/api/transfers").header("X-User-Id", "1").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(BODY);
    }
}
