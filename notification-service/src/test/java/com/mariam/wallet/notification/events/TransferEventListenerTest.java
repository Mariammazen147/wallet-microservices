package com.mariam.wallet.notification.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.mariam.wallet.notification.service.NotificationService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class TransferEventListenerTest {

    private final TransferEventListener listener =
            new TransferEventListener(new ObjectMapper().registerModule(new JavaTimeModule()), mock(NotificationService.class));

    @Test
    void parsesAValidEvent() {
        TransferEvent event = listener.parse("""
                {"eventId":"8d0e4b8e-1b8a-4f57-9a0e-0d6f4f1d2c11","type":"TransferCompleted",
                 "transferId":"0b6f2a52-3c4d-4e5f-8a9b-1c2d3e4f5a6b","senderId":1,"receiverId":2,
                 "amount":10.50,"currency":"EGP","occurredAt":"2026-03-01T10:00:00Z"}
                """);

        assertThat(event.amount()).isEqualByComparingTo("10.50");
        assertThat(event.senderId()).isEqualTo(1L);
    }

    @Test
    void rejectsInvalidJson() {
        assertThatThrownBy(() -> listener.parse("not json")).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void rejectsEventWithMissingFields() {
        assertThatThrownBy(() -> listener.parse("{\"type\":\"TransferCompleted\"}")).isInstanceOf(InvalidEventException.class);
    }
}
