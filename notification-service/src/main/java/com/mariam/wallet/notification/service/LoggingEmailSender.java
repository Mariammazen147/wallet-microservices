package com.mariam.wallet.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Email stub: writes the email to the log instead of sending it. */
@Component
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(Long userId, String subject, String body) {
        log.info("[EMAIL STUB] to user {} | {} | {}", userId, subject, body);
    }
}
