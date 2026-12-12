package com.mariam.wallet.notification.api;

import com.mariam.wallet.notification.domain.Notification;
import com.mariam.wallet.notification.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(NotificationController.class)
class NotificationControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    void listsNotificationsOfTheCallingUser() throws Exception {
        when(notificationService.latestFor(3L, 20)).thenReturn(List.of(
                new Notification(UUID.randomUUID(), 3L, UUID.randomUUID(), "EMAIL", "You received 5.00 EGP from user 1.")));

        mvc.perform(get("/api/notifications").header("X-User-Id", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].message").value("You received 5.00 EGP from user 1."))
                .andExpect(jsonPath("$[0].channel").value("EMAIL"));
    }

    @Test
    void limitOutOfRangeIsRejected() throws Exception {
        mvc.perform(get("/api/notifications").header("X-User-Id", "3").param("limit", "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.limit").exists());
    }
}
