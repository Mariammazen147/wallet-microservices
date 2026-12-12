package com.mariam.wallet.wallet.api;

import com.mariam.wallet.wallet.api.dto.LedgerTransactionResponse;
import com.mariam.wallet.wallet.api.dto.LedgerVerificationReport;
import com.mariam.wallet.wallet.api.dto.TransferStepRequest;
import com.mariam.wallet.wallet.service.LedgerVerificationService;
import com.mariam.wallet.wallet.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service API. The gateway has no route to /internal/**, so only services inside
 * the private network (transfer-service) can call it. Every step is idempotent per transfer id.
 */
@RestController
@RequestMapping("/internal")
@Tag(name = "Internal", description = "Called by transfer-service, not exposed through the gateway")
public class InternalTransferController {

    private final WalletService walletService;
    private final LedgerVerificationService verificationService;

    public InternalTransferController(WalletService walletService, LedgerVerificationService verificationService) {
        this.walletService = walletService;
        this.verificationService = verificationService;
    }

    @PostMapping("/transfers/{transferId}/debit")
    @Operation(summary = "Step 1: move money from the sender to the clearing account")
    public LedgerTransactionResponse debit(@PathVariable String transferId, @Valid @RequestBody TransferStepRequest request) {
        return walletService.debitForTransfer(transferId, request.userId(), request.currency(), request.amount());
    }

    @PostMapping("/transfers/{transferId}/credit")
    @Operation(summary = "Step 2: move money from the clearing account to the receiver")
    public LedgerTransactionResponse credit(@PathVariable String transferId, @Valid @RequestBody TransferStepRequest request) {
        return walletService.creditForTransfer(transferId, request.userId(), request.currency(), request.amount());
    }

    @PostMapping("/transfers/{transferId}/refund")
    @Operation(summary = "Compensation: give the money back to the sender if the credit failed")
    public LedgerTransactionResponse refund(@PathVariable String transferId, @Valid @RequestBody TransferStepRequest request) {
        return walletService.refundTransfer(transferId, request.userId(), request.currency(), request.amount());
    }

    @GetMapping("/ledger/verify")
    @Operation(summary = "Check debits == credits per currency and cached balances == ledger balances")
    public LedgerVerificationReport verifyLedger() {
        return verificationService.verify();
    }
}
