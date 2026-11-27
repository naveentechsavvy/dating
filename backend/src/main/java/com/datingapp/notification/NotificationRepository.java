package com.datingapp.notification;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code notifications} and {@code device_tokens}, owned by this module. */
@Repository
class NotificationRepository {

    private final NamedParameterJdbcTemplate jdbc;

    NotificationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Row(UUID id, String type, String title, String body, String payloadJson, Instant readAt,
               Instant createdAt) {
    }

    Row insert(UUID userId, String type, String title, String body, String payloadJson, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notifications (id, user_id, type, title, body, payload, created_at)
                VALUES (:id, :user, :type, :title, :body, CAST(:payload AS jsonb), :now)""",
                new MapSqlParameterSource("id", id).addValue("user", userId).addValue("type", type)
                        .addValue("title", title).addValue("body", body).addValue("payload", payloadJson)
                        .addValue("now", Timestamp.from(now)));
        return new Row(id, type, title, body, payloadJson, null, now);
    }

    List<Row> page(UUID userId, Instant before, int limit) {
        return jdbc.query("""
                SELECT id, type, title, body, payload::text AS payload, read_at, created_at
                  FROM notifications
                 WHERE user_id = :user AND (CAST(:before AS timestamptz) IS NULL OR created_at < :before)
                 ORDER BY created_at DESC, id DESC
                 LIMIT :limit""",
                new MapSqlParameterSource("user", userId)
                        .addValue("before", before == null ? null : Timestamp.from(before))
                        .addValue("limit", limit),
                (rs, i) -> {
                    Timestamp read = rs.getTimestamp("read_at");
                    return new Row(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("title"),
                            rs.getString("body"), rs.getString("payload"), read == null ? null : read.toInstant(),
                            rs.getTimestamp("created_at").toInstant());
                });
    }

    int unreadCount(UUID userId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = :user AND read_at IS NULL",
                new MapSqlParameterSource("user", userId), Integer.class);
        return count == null ? 0 : count;
    }

    /** Marks one notification read; returns false if it is not this user's. */
    boolean markRead(UUID userId, UUID id, Instant now) {
        return jdbc.update("""
                UPDATE notifications SET read_at = COALESCE(read_at, :now) WHERE id = :id AND user_id = :user""",
                new MapSqlParameterSource("id", id).addValue("user", userId)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    void markAllRead(UUID userId, Instant now) {
        jdbc.update("UPDATE notifications SET read_at = :now WHERE user_id = :user AND read_at IS NULL",
                new MapSqlParameterSource("user", userId).addValue("now", Timestamp.from(now)));
    }

    /** A token belongs to the last account that registered it (a phone can change accounts). */
    void upsertDevice(UUID userId, String token, String platform, Instant now) {
        jdbc.update("""
                INSERT INTO device_tokens (user_id, token, platform, last_seen_at, created_at)
                VALUES (:user, :token, :platform, :now, :now)
                ON CONFLICT (token) DO UPDATE
                   SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, last_seen_at = EXCLUDED.last_seen_at""",
                new MapSqlParameterSource("user", userId).addValue("token", token).addValue("platform", platform)
                        .addValue("now", Timestamp.from(now)));
    }

    void deleteDevice(UUID userId, String token) {
        jdbc.update("DELETE FROM device_tokens WHERE user_id = :user AND token = :token",
                new MapSqlParameterSource("user", userId).addValue("token", token));
    }

    void deleteTokens(List<String> tokens) {
        if (!tokens.isEmpty()) {
            jdbc.update("DELETE FROM device_tokens WHERE token IN (:tokens)", new MapSqlParameterSource("tokens", tokens));
        }
    }

    List<String> tokensFor(UUID userId) {
        return jdbc.queryForList("SELECT token FROM device_tokens WHERE user_id = :user",
                new MapSqlParameterSource("user", userId), String.class);
    }
}
