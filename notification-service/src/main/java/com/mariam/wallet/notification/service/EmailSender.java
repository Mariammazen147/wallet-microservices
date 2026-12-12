package com.mariam.wallet.notification.service;

/** Port for delivering a notification. Swap the logging stub for SMTP, SMS or push in production. */
public interface EmailSender {

    void send(Long userId, String subject, String body);
}
