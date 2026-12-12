package com.mariam.wallet.transfer.domain;

/** KYC status as carried in the JWT; decides which daily limit applies. */
public enum KycLevel {
    UNVERIFIED,
    VERIFIED;

    /** Anything missing or unknown is treated as the most restrictive level. */
    public static KycLevel fromHeader(String value) {
        return "VERIFIED".equalsIgnoreCase(value) ? VERIFIED : UNVERIFIED;
    }
}
