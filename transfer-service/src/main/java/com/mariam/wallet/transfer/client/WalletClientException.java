package com.mariam.wallet.transfer.client;

/** wallet-service answered with a 4xx: a definite "no" (e.g. INSUFFICIENT_FUNDS, WALLET_NOT_FOUND). */
public class WalletClientException extends RuntimeException {

    private final int status;
    private final String code;

    public WalletClientException(int status, String code) {
        super("wallet-service rejected the request: " + status + " " + code);
        this.status = status;
        this.code = code;
    }

    public int getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
