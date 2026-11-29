package com.demarket.notification;

import com.demarket.notification.NotificationRepositories.DeviceTokenRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sends push notifications off the request thread and prunes dead device tokens. */
@Service
public class PushDispatcher {

    private final DeviceTokenRepository devices;
    private final PushGateway gateway;

    public PushDispatcher(DeviceTokenRepository devices, PushGateway gateway) {
        this.devices = devices;
        this.gateway = gateway;
    }

    @Async
    @Transactional
    public void pushToUser(UUID userId, String title, String body, Map<String, String> data) {
        List<String> tokens = devices.findByUserId(userId).stream().map(DeviceToken::getToken).toList();
        if (tokens.isEmpty()) return;
        List<String> invalid = gateway.send(tokens, title, body, data);
        if (!invalid.isEmpty()) devices.deleteByTokenIn(invalid);
    }
}
