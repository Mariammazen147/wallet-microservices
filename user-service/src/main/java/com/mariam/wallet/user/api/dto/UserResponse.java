package com.mariam.wallet.user.api.dto;

import com.mariam.wallet.user.domain.KycStatus;
import com.mariam.wallet.user.domain.User;

import java.time.Instant;

public record UserResponse(Long id, String email, String fullName, KycStatus kycStatus, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getKycStatus(), user.getCreatedAt());
    }
}
