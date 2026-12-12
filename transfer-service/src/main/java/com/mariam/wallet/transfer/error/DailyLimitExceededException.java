package com.mariam.wallet.transfer.error;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class DailyLimitExceededException extends BusinessException {

    public DailyLimitExceededException(BigDecimal limit, BigDecimal usedToday, String currency) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "DAILY_LIMIT_EXCEEDED",
                "Daily limit of " + money(limit) + " " + currency + " exceeded (already sent today: "
                        + money(usedToday) + " " + currency + ")");
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
