package com.mariam.wallet.user.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record KycRequest(
        @NotBlank @Pattern(regexp = "\\d{14}", message = "must be exactly 14 digits") String nationalId) {
}
