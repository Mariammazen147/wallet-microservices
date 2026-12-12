package com.mariam.wallet.notification.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/** The single error body every service returns, so clients parse errors one way. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(Instant timestamp, int status, String error, String code, String message, String path,
                       Map<String, String> fieldErrors) {
}
