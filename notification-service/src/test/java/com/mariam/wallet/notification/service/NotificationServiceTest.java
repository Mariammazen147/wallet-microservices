package com.mariam.wallet.notification.service;

import com.mariam.wallet.notification.domain.Notification;
import com.mariam.wallet.notification.domain.NotificationRepository;
import com.mariam.wallet.notification.events.TransferEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notifications;
    @Mock
    private EmailSender emailSender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, emailSender);
    }

    @Test
    void completedTransferNotifiesSenderAndReceiver() {
        service.handle(event(TransferEvent.COMPLETED, null));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(Notification::getUserId).containsExactly(1L, 2L);
        assertThat(saved.getAllValues().get(0).getMessage()).isEqualTo("You sent 250.00 EGP to user 2.");
        assertThat(saved.getAllValues().get(1).getMessage()).isEqualTo("You received 250.00 EGP from user 1.");
        verify(emailSender).send(eq(1L), eq("Money sent"), any());
        verify(emailSender).send(eq(2L), eq("Money received"), any());
    }

    @Test
    void failedTransferNotifiesOnlyTheSender() {
        service.handle(event(TransferEvent.FAILED, "INSUFFICIENT_FUNDS"));

        verify(notifications, times(1)).save(any());
        verify(emailSender).send(eq(1L), eq("Transfer failed"), contains("INSUFFICIENT_FUNDS"));
    }

    @Test
    void duplicateEventIsIgnored() {
        when(notifications.existsByEventIdAndUserId(any(), anyLong())).thenReturn(true);

        service.handle(event(TransferEvent.COMPLETED, null));

        verify(notifications, never()).save(any());
        verifyNoInteractions(emailSender);
    }

    @Test
    void unknownEventTypeIsIgnored() {
        service.handle(event("TransferReversed", null));

        verify(notifications, never()).save(any());
    }

    private static TransferEvent event(String type, String reason) {
        return new TransferEvent(UUID.randomUUID(), type, UUID.randomUUID(), 1L, 2L, new BigDecimal("250.00"),
                "EGP", reason, Instant.now());
    }
}
