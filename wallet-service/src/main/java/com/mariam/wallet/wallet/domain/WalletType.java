package com.mariam.wallet.wallet.domain;

public enum WalletType {
    /** A customer's wallet. Its balance can never go below zero. */
    USER,
    /** An internal account of the wallet company (cash in/out, transfer clearing). */
    SYSTEM
}
