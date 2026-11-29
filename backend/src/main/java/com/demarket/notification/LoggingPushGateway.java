package com.demarket.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Default gateway when FCM is not enabled: just logs. */
@Component
@ConditionalOnProperty(name = "demarket.push.fcm.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingPushGateway implements PushGateway {

    private static final Logger log = LoggerFactory.getLogger(LoggingPushGateway.class);

    @Override
    public List<String> send(Collection<String> deviceTokens, String title, String body, Map<String, String> data) {
        log.debug("[push disabled] would notify {} device(s): {} - {}", deviceTokens.size(), title, body);
        return List.of();
    }
}
