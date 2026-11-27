package com.datingapp.notification;

import com.datingapp.common.realtime.UserEvents;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-app notifications (stored, listed, marked read), delivered live over the WebSocket and as a push
 * notification when a push provider is configured.
 */
@Service
public class NotificationService {

    public enum Type { NEW_LIKE, NEW_MATCH, NEW_MESSAGE, VERIFICATION_UPDATE, ACCOUNT_UPDATE, SUBSCRIPTION_UPDATE }

    public enum Platform { ANDROID, IOS, WEB }

    static final int MAX_PAGE = 50;

    private final NotificationRepository repository;
    private final UserEvents userEvents;
    private final PushSender push;
    private final JsonMapper json;
    private final Clock clock;

    NotificationService(NotificationRepository repository, UserEvents userEvents, PushSender push, JsonMapper json,
                        Clock clock) {
        this.repository = repository;
        this.userEvents = userEvents;
        this.push = push;
        this.json = json;
        this.clock = clock;
    }

    public record NotificationView(UUID id, Type type, String title, String body, Map<String, String> payload,
                                   boolean read, Instant createdAt) {
    }

    public record UnreadCount(int count) {
    }

    /** Stores a notification, sends it live to open apps, and pushes it. Runs in its own transaction. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotificationView notify(UUID userId, Type type, String title, String body, Map<String, String> payload) {
        NotificationRepository.Row row = repository.insert(userId, type.name(), title, body,
                json.writeValueAsString(payload), clock.instant());
        NotificationView view = toView(row);
        userEvents.send(userId, UserEvents.Type.NOTIFICATION, view);
        pushOnly(userId, title, body, Map.of("type", type.name()), payload);
        return view;
    }

    /** Push without storing (used for chat messages, which have their own unread counts). */
    public void pushOnly(UUID userId, String title, String body, Map<String, String> base, Map<String, String> extra) {
        if (!push.enabled()) {
            return;
        }
        List<String> tokens = repository.tokensFor(userId);
        Map<String, String> data = new java.util.HashMap<>(base);
        data.putAll(extra);
        repository.deleteTokens(push.send(tokens, title, body, data));
    }

    @Transactional(readOnly = true)
    public List<NotificationView> list(UUID userId, Instant before, int limit) {
        return repository.page(userId, before, Math.clamp(limit, 1, MAX_PAGE)).stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public UnreadCount unreadCount(UUID userId) {
        return new UnreadCount(repository.unreadCount(userId));
    }

    @Transactional
    public boolean markRead(UUID userId, UUID notificationId) {
        return repository.markRead(userId, notificationId, clock.instant());
    }

    @Transactional
    public void markAllRead(UUID userId) {
        repository.markAllRead(userId, clock.instant());
    }

    @Transactional
    public void registerDevice(UUID userId, String token, Platform platform) {
        repository.upsertDevice(userId, token, platform.name(), clock.instant());
    }

    @Transactional
    public void unregisterDevice(UUID userId, String token) {
        repository.deleteDevice(userId, token);
    }

    public boolean pushEnabled() {
        return push.enabled();
    }

    private NotificationView toView(NotificationRepository.Row row) {
        Map<String, String> payload = row.payloadJson() == null ? Map.of()
                : json.readValue(row.payloadJson(), new TypeReference<Map<String, String>>() { });
        return new NotificationView(row.id(), Type.valueOf(row.type()), row.title(), row.body(), payload,
                row.readAt() != null, row.createdAt());
    }
}
