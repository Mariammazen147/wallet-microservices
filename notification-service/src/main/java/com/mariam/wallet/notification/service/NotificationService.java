package com.mariam.wallet.notification.service;

import com.mariam.wallet.notification.domain.Notification;
import com.mariam.wallet.notification.domain.NotificationRepository;
import com.mariam.wallet.notification.events.TransferEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NotificationService {

    static final String CHANNEL = "EMAIL";
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final EmailSender emailSender;

    public NotificationService(NotificationRepository notifications, EmailSender emailSender) {
        this.notifications = notifications;
        this.emailSender = emailSender;
    }

    /**
     * Records and sends the notifications for one event. Kafka may deliver the same event more
     * than once, so each (event, user) pair is processed only once (an idempotent consumer).
     */
    @Transactional
    public void handle(TransferEvent event) {
        String amount = event.amount().toPlainString() + " " + event.currency();
        if (TransferEvent.COMPLETED.equals(event.type())) {
            notify(event, event.senderId(), "Money sent",
                    "You sent " + amount + " to user " + event.receiverId() + ".");
            notify(event, event.receiverId(), "Money received",
                    "You received " + amount + " from user " + event.senderId() + ".");
        } else if (TransferEvent.FAILED.equals(event.type())) {
            notify(event, event.senderId(), "Transfer failed",
                    "Your transfer of " + amount + " to user " + event.receiverId() + " failed ("
                            + event.failureReason() + "). No money was taken from your wallet.");
        } else {
            log.warn("Ignoring unknown event type {} ({})", event.type(), event.eventId());
        }
    }

    public List<Notification> latestFor(Long userId, int limit) {
        return notifications.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, limit));
    }

    private void notify(TransferEvent event, Long userId, String subject, String message) {
        if (notifications.existsByEventIdAndUserId(event.eventId(), userId)) {
            log.info("Duplicate event {} for user {} ignored", event.eventId(), userId);
            return;
        }
        notifications.save(new Notification(event.eventId(), userId, event.transferId(), CHANNEL, message));
        // If sending throws, the transaction rolls back and Kafka redelivers the event (retry)
        emailSender.send(userId, subject, message);
    }
}
