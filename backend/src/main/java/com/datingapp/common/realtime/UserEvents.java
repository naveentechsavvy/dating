package com.datingapp.common.realtime;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Pushes live events to a signed-in user's open WebSocket sessions (all their devices).
 * Clients subscribe to {@value #DESTINATION} and receive {@code { type, data }}.
 * Delivery is best effort: clients always reload from the REST API when they reconnect.
 */
@Component
public class UserEvents {

    public static final String DESTINATION = "/queue/events";

    public enum Type { MESSAGE, READ, NOTIFICATION, TYPING, REACTION }

    public record Envelope(Type type, Object data) {
    }

    private final SimpMessagingTemplate messaging;

    public UserEvents(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public void send(UUID userId, Type type, Object data) {
        messaging.convertAndSendToUser(userId.toString(), DESTINATION, new Envelope(type, data));
    }
}
