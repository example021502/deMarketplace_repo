package com.demarket.notification;

import com.demarket.common.exception.ApiException;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.notification.NotificationRepositories.DeviceTokenRepository;
import com.demarket.notification.NotificationRepositories.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class NotificationService {

    /** Notification type constants (stored as text so new types need no migration). */
    public static final class Type {
        public static final String LISTING_APPROVED = "LISTING_APPROVED";
        public static final String LISTING_REJECTED = "LISTING_REJECTED";
        public static final String LISTING_SUSPENDED = "LISTING_SUSPENDED";
        public static final String LISTING_EXPIRING = "LISTING_EXPIRING";
        public static final String LISTING_EXPIRED = "LISTING_EXPIRED";
        public static final String FAVORITE_PRICE_DROP = "FAVORITE_PRICE_DROP";
        public static final String FAVORITE_SOLD = "FAVORITE_SOLD";
        public static final String NEW_REVIEW = "NEW_REVIEW";
        public static final String VERIFICATION = "VERIFICATION";
        public static final String ORDER = "ORDER";
        public static final String PAYMENT = "PAYMENT";
        public static final String DELIVERY = "DELIVERY";
        public static final String SUBSCRIPTION = "SUBSCRIPTION";
        public static final String PROMOTION = "PROMOTION";
        public static final String ACCOUNT = "ACCOUNT";
        public static final String REPORT = "REPORT";
        public static final String NEW_MESSAGE = "NEW_MESSAGE";

        private Type() {}
    }

    public record NotificationDto(UUID id, String type, String title, String message, String referenceType,
                                  String referenceId, boolean read, Instant createdAt) {}

    public record RegisterDeviceRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 400) String token,
                                        @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 20) String platform) {}

    private final NotificationRepository notifications;
    private final DeviceTokenRepository devices;
    private final PushDispatcher push;

    public NotificationService(NotificationRepository notifications, DeviceTokenRepository devices, PushDispatcher push) {
        this.notifications = notifications;
        this.devices = devices;
        this.push = push;
    }

    /** Stores an in-app notification and pushes it to the user's devices. */
    public void notify(UUID userId, String type, String title, String message, String referenceType, Object referenceId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setNotificationType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setReferenceType(referenceType);
        n.setReferenceId(referenceId == null ? null : referenceId.toString());
        notifications.save(n);
        Map<String, String> data = new HashMap<>();
        data.put("type", type);
        if (referenceType != null) data.put("referenceType", referenceType);
        if (referenceId != null) data.put("referenceId", referenceId.toString());
        push.pushToUser(userId, title, message, data);
    }

    public void notifyAll(Collection<UUID> userIds, String type, String title, String message, String referenceType, Object referenceId) {
        userIds.forEach(id -> notify(id, type, title, message, referenceType, referenceId));
    }

    /** Push only (no stored notification) - used for chat messages, which have their own unread counters. */
    public void pushOnly(UUID userId, String title, String body, Map<String, String> data) {
        push.pushToUser(userId, title, body, data);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationDto> list(UUID userId, int page, int size) {
        return PageResponse.of(notifications.findByUserIdOrderByCreatedAtDesc(userId, Paging.of(page, size)), NotificationService::toDto);
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return notifications.countByUserIdAndReadFalse(userId);
    }

    public void markRead(UUID userId, UUID id) {
        Notification n = notifications.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Notification not found."));
        n.setRead(true);
    }

    public void markAllRead(UUID userId) {
        notifications.markAllRead(userId);
    }

    public void registerDevice(UUID userId, RegisterDeviceRequest req) {
        devices.findByToken(req.token()).ifPresentOrElse(d -> {
            d.setUserId(userId);      // token moved to a different account on the same phone
            d.setPlatform(req.platform());
        }, () -> {
            DeviceToken d = new DeviceToken();
            d.setUserId(userId);
            d.setToken(req.token());
            d.setPlatform(req.platform());
            devices.save(d);
        });
    }

    public void unregisterDevice(String token) {
        devices.deleteByToken(token);
    }

    private static NotificationDto toDto(Notification n) {
        return new NotificationDto(n.getId(), n.getNotificationType(), n.getTitle(), n.getMessage(), n.getReferenceType(),
                n.getReferenceId(), n.isRead(), n.getCreatedAt());
    }
}
