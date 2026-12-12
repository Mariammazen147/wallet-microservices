package com.mariam.wallet.user.domain;

public enum KycStatus {
    /** Registered but has not submitted identity details yet. Lower daily transfer limit. */
    UNVERIFIED,
    /** National ID submitted and passed validation. Higher daily transfer limit. */
    VERIFIED
}
