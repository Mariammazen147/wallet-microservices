package com.mariam.wallet.transfer.client;

/**
 * wallet-service could not be reached, timed out or returned a 5xx. The outcome of the call is
 * UNKNOWN: the step may or may not have been applied, so the saga must treat it carefully.
 */
public class WalletUnavailableException extends RuntimeException {

    public WalletUnavailableException(String step, Throwable cause) {
        super("wallet-service unavailable during " + step + ": " + cause.getMessage(), cause);
    }
}
