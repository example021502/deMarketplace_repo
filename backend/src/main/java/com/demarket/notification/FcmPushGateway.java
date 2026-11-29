package com.demarket.notification;

import com.demarket.common.config.AppProperties;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Firebase Cloud Messaging delivery. Enable with demarket.push.fcm.enabled=true and a service-account JSON file. */
@Component
@ConditionalOnProperty(name = "demarket.push.fcm.enabled", havingValue = "true")
public class FcmPushGateway implements PushGateway {

    private static final Logger log = LoggerFactory.getLogger(FcmPushGateway.class);

    private final AppProperties props;

    public FcmPushGateway(AppProperties props) {
        this.props = props;
    }

    @PostConstruct
    void init() throws IOException {
        String file = props.getPush().getFcm().getCredentialsFile();
        if (file == null || file.isBlank()) {
            throw new IllegalStateException("demarket.push.fcm.credentials-file is required when FCM is enabled");
        }
        if (FirebaseApp.getApps().isEmpty()) {
            try (FileInputStream in = new FileInputStream(file)) {
                FirebaseApp.initializeApp(FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in)).build());
            }
        }
    }

    @Override
    public List<String> send(Collection<String> deviceTokens, String title, String body, Map<String, String> data) {
        List<String> invalid = new ArrayList<>();
        for (String token : deviceTokens) {
            try {
                FirebaseMessaging.getInstance().send(Message.builder()
                        .setToken(token)
                        .setNotification(com.google.firebase.messaging.Notification.builder().setTitle(title).setBody(body).build())
                        .putAllData(data)
                        .build());
            } catch (FirebaseMessagingException e) {
                if (e.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED || e.getMessagingErrorCode() == MessagingErrorCode.INVALID_ARGUMENT) {
                    invalid.add(token);
                } else {
                    log.warn("FCM send failed: {}", e.getMessage());
                }
            }
        }
        return invalid;
    }
}
