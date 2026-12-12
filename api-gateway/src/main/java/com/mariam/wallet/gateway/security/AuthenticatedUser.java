package com.mariam.wallet.gateway.security;

public record AuthenticatedUser(String userId, String kycStatus) {
}
