package com.mariam.wallet.notification.api;

import com.mariam.wallet.notification.domain.Notification;
import com.mariam.wallet.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications", description = "Notifications of the logged-in user")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "My latest notifications")
    public List<NotificationResponse> list(@RequestHeader("X-User-Id") Long userId,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return notificationService.latestFor(userId, limit).stream().map(NotificationResponse::from).toList();
    }

    public record NotificationResponse(Long id, UUID transferId, String channel, String message, Instant createdAt) {

        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getTransferId(), n.getChannel(), n.getMessage(), n.getCreatedAt());
        }
    }
}
