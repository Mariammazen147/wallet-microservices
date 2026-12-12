package com.mariam.wallet.wallet.domain;

/**
 * Internal accounts that sit on the other side of every customer movement,
 * so each ledger transaction always has a debit and a matching credit.
 */
public enum SystemAccount {
    /** Money entering/leaving the system (top-ups and withdrawals, e.g. via a bank card or a cash-in outlet). */
    CASH,
    /** Holds money between the debit and the credit step of a P2P transfer. */
    TRANSFER_CLEARING
}
