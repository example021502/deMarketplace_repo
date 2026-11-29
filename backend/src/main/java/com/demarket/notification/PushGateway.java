package com.demarket.notification;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Push delivery abstraction (Firebase Cloud Messaging in production). */
public interface PushGateway {

    /** Sends to the given device tokens and returns the tokens that are no longer valid and should be deleted. */
    List<String> send(Collection<String> deviceTokens, String title, String body, Map<String, String> data);
}
