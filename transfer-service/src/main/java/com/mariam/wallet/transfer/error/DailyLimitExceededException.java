package com.mariam.wallet.transfer.error;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

public class DailyLimitExceededException extends BusinessException {

    public DailyLimitExceededException(BigDecimal limit, BigDecimal usedToday, String currency) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "DAILY_LIMIT_EXCEEDED",
                "Daily limit of " + limit.toPlainString() + " " + currency + " exceeded (already sent today: "
                        + usedToday.toPlainString() + " " + currency + ")");
    }
}
