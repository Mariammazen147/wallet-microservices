package com.mariam.wallet.wallet.api;

import com.mariam.wallet.wallet.api.dto.AmountRequest;
import com.mariam.wallet.wallet.api.dto.CreateWalletRequest;
import com.mariam.wallet.wallet.api.dto.StatementResponse;
import com.mariam.wallet.wallet.api.dto.WalletResponse;
import com.mariam.wallet.wallet.domain.CurrencyCode;
import com.mariam.wallet.wallet.service.WalletService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Customer-facing wallet API. The user id comes from the gateway (X-User-Id), never from the body. */
@RestController
@Validated
@RequestMapping("/api/wallets")
@Tag(name = "Wallets", description = "Wallets of the logged-in user")
public class WalletController {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a wallet (currency defaults to EGP)")
    public WalletResponse create(@RequestHeader(USER_ID_HEADER) Long userId,
                                 @RequestBody(required = false) CreateWalletRequest request) {
        CurrencyCode currency = request == null ? CurrencyCode.EGP : request.currencyOrDefault();
        return walletService.createWallet(userId, currency);
    }

    @GetMapping
    @Operation(summary = "List my wallets")
    public List<WalletResponse> list(@RequestHeader(USER_ID_HEADER) Long userId) {
        return walletService.listWallets(userId);
    }

    @GetMapping("/{currency}")
    @Operation(summary = "Get one wallet and its balance")
    public WalletResponse get(@RequestHeader(USER_ID_HEADER) Long userId, @PathVariable CurrencyCode currency) {
        return walletService.getWallet(userId, currency);
    }

    @PostMapping("/{currency}/top-up")
    @Operation(summary = "Add money to a wallet (optional Idempotency-Key makes retries safe)")
    public WalletResponse topUp(@RequestHeader(USER_ID_HEADER) Long userId, @PathVariable CurrencyCode currency,
                                @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) @Size(max = 64) String key,
                                @Valid @RequestBody AmountRequest request) {
        return walletService.topUp(userId, currency, request.amount(), key);
    }

    @PostMapping("/{currency}/withdraw")
    @Operation(summary = "Take money out of a wallet (fails with 422 on insufficient funds)")
    public WalletResponse withdraw(@RequestHeader(USER_ID_HEADER) Long userId, @PathVariable CurrencyCode currency,
                                   @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) @Size(max = 64) String key,
                                   @Valid @RequestBody AmountRequest request) {
        return walletService.withdraw(userId, currency, request.amount(), key);
    }

    @GetMapping("/{currency}/statement")
    @Operation(summary = "Latest ledger entries plus a check that the balance matches the ledger")
    public StatementResponse statement(@RequestHeader(USER_ID_HEADER) Long userId, @PathVariable CurrencyCode currency,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return walletService.statement(userId, currency, limit);
    }
}
