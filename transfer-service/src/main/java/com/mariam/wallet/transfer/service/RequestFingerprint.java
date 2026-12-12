package com.mariam.wallet.transfer.service;

import com.mariam.wallet.transfer.api.dto.CreateTransferRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 of the meaningful request fields. 100, 100.0 and 100.00 give the same fingerprint. */
public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    public static String of(CreateTransferRequest request) {
        String canonical = request.receiverId() + "|" + request.currencyOrDefault() + "|"
                + request.amount().stripTrailingZeros().toPlainString() + "|"
                + (request.note() == null ? "" : request.note());
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
