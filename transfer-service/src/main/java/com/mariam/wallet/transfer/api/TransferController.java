package com.mariam.wallet.transfer.api;

import com.mariam.wallet.transfer.api.dto.CreateTransferRequest;
import com.mariam.wallet.transfer.api.dto.TransferResponse;
import com.mariam.wallet.transfer.domain.KycLevel;
import com.mariam.wallet.transfer.service.TransferService;
import com.mariam.wallet.transfer.service.TransferService.TransferResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transfers")
@Tag(name = "Transfers", description = "Peer-to-peer transfers")
public class TransferController {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String KYC_HEADER = "X-User-Kyc";
    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Send money. Requires an Idempotency-Key header; 201 when new, 200 when replayed")
    public ResponseEntity<TransferResponse> create(
            @RequestHeader(USER_ID_HEADER) Long userId,
            @RequestHeader(value = KYC_HEADER, required = false) String kyc,
            @RequestHeader(IDEMPOTENCY_KEY_HEADER)
            @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "must be 1-64 letters, digits, '-' or '_'") String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {
        TransferResult result = transferService.createTransfer(userId, KycLevel.fromHeader(kyc), idempotencyKey, request);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(TransferResponse.from(result.transfer()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a transfer I sent or received")
    public TransferResponse get(@RequestHeader(USER_ID_HEADER) Long userId, @PathVariable UUID id) {
        return TransferResponse.from(transferService.getTransfer(userId, id));
    }

    @GetMapping
    @Operation(summary = "My latest transfers (sent and received)")
    public List<TransferResponse> list(@RequestHeader(USER_ID_HEADER) Long userId,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return transferService.listTransfers(userId, limit).stream().map(TransferResponse::from).toList();
    }
}
