package com.demarket.notification;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import com.demarket.common.web.PageResponse;
import com.demarket.notification.NotificationService.NotificationDto;
import com.demarket.notification.NotificationService.RegisterDeviceRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<NotificationDto> list(@AuthenticationPrincipal AuthenticatedUser user,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.list(user.getUserId(), page, size);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("count", service.unreadCount(user.getUserId()));
    }

    @PostMapping("/{id}/read")
    public MessageResponse markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        service.markRead(user.getUserId(), id);
        return MessageResponse.of("Marked as read.");
    }

    @PostMapping("/read-all")
    public MessageResponse markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
        service.markAllRead(user.getUserId());
        return MessageResponse.of("All notifications marked as read.");
    }

    /** Registers the device's FCM token for push notifications. */
    @PostMapping("/devices")
    public MessageResponse registerDevice(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody RegisterDeviceRequest request) {
        service.registerDevice(user.getUserId(), request);
        return MessageResponse.of("Device registered.");
    }

    @DeleteMapping("/devices")
    public MessageResponse unregisterDevice(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam String token) {
        service.unregisterDevice(token);
        return MessageResponse.of("Device removed.");
    }
}
