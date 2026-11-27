package com.datingapp.chat;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Messages, voice attachments and icebreakers (tables owned by the chat module). */
@Repository
class ChatRepository {

    private static final String MESSAGE_COLUMNS = """
            m.id, m.match_id, m.sender_id, m.type, m.body, m.icebreaker_id, m.client_message_id,
            m.created_at, m.read_at, m.context, a.duration_ms, a.width, a.height""";

    private final NamedParameterJdbcTemplate jdbc;

    ChatRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record MessageRow(UUID id, UUID matchId, UUID senderId, String type, String body, UUID icebreakerId,
                      UUID clientMessageId, Instant createdAt, Instant readAt, String context, Integer durationMs,
                      Integer width, Integer height) {
    }

    /**
     * The other participant, if {@code userId} may chat in this match: the match is active, the user is in
     * it, the other account is active, and neither has blocked the other.
     */
    Optional<UUID> otherParticipant(UUID matchId, UUID userId) {
        return jdbc.queryForList("""
                SELECT CASE WHEN mt.user_low_id = :user THEN mt.user_high_id ELSE mt.user_low_id END
                  FROM matches mt
                  JOIN users other ON other.id = CASE WHEN mt.user_low_id = :user THEN mt.user_high_id
                                                      ELSE mt.user_low_id END
                 WHERE mt.id = :match AND mt.status = 'ACTIVE'
                   AND (mt.user_low_id = :user OR mt.user_high_id = :user)
                   AND other.status = 'ACTIVE'
                   AND NOT EXISTS (SELECT 1 FROM blocks b
                                    WHERE (b.blocker_id = mt.user_low_id AND b.blocked_id = mt.user_high_id)
                                       OR (b.blocker_id = mt.user_high_id AND b.blocked_id = mt.user_low_id))""",
                new MapSqlParameterSource("match", matchId).addValue("user", userId), UUID.class)
                .stream().findFirst();
    }

    /** Inserts the message unless this sender already sent one with the same client id. Returns true if inserted. */
    boolean insertMessage(UUID id, UUID matchId, UUID senderId, String type, String body, UUID icebreakerId,
                          UUID clientMessageId, Instant now, boolean flagged, String context) {
        return jdbc.update("""
                INSERT INTO messages (id, match_id, sender_id, type, body, icebreaker_id, client_message_id,
                                      created_at, flagged, context)
                VALUES (:id, :match, :sender, :type, :body, :icebreaker, :client, :now, :flagged, :context)
                ON CONFLICT (sender_id, client_message_id) DO NOTHING""",
                new MapSqlParameterSource("id", id).addValue("match", matchId).addValue("sender", senderId)
                        .addValue("type", type).addValue("body", body).addValue("icebreaker", icebreakerId)
                        .addValue("client", clientMessageId).addValue("now", Timestamp.from(now))
                        .addValue("flagged", flagged).addValue("context", context)) == 1;
    }

    /** {@code durationMs} for audio, {@code width}/{@code height} for images; the others are null. */
    void insertAttachment(UUID messageId, String objectKey, String contentType, long size, Integer durationMs,
                          Integer width, Integer height) {
        jdbc.update("""
                INSERT INTO message_attachments (message_id, object_key, content_type, size_bytes, duration_ms,
                                                 width, height)
                VALUES (:message, :key, :type, :size, :duration, :width, :height)""",
                new MapSqlParameterSource("message", messageId).addValue("key", objectKey)
                        .addValue("type", contentType).addValue("size", size).addValue("duration", durationMs)
                        .addValue("width", width).addValue("height", height));
    }

    void touchMatch(UUID matchId, Instant now) {
        jdbc.update("UPDATE matches SET last_message_at = :now, updated_at = :now WHERE id = :match",
                new MapSqlParameterSource("match", matchId).addValue("now", Timestamp.from(now)));
    }

    Optional<MessageRow> findBySenderAndClientId(UUID senderId, UUID clientMessageId) {
        return jdbc.query("SELECT " + MESSAGE_COLUMNS + " " + """
                 FROM messages m LEFT JOIN message_attachments a ON a.message_id = m.id
                WHERE m.sender_id = :sender AND m.client_message_id = :client""",
                new MapSqlParameterSource("sender", senderId).addValue("client", clientMessageId), ROW)
                .stream().findFirst();
    }

    Optional<MessageRow> findById(UUID messageId) {
        return jdbc.query("SELECT " + MESSAGE_COLUMNS + " " + """
                 FROM messages m LEFT JOIN message_attachments a ON a.message_id = m.id
                WHERE m.id = :id AND m.deleted_at IS NULL""", new MapSqlParameterSource("id", messageId), ROW)
                .stream().findFirst();
    }

    /** Newest first, strictly older than {@code before} when given. */
    List<MessageRow> page(UUID matchId, Instant before, int limit) {
        return jdbc.query("SELECT " + MESSAGE_COLUMNS + " " + """
                 FROM messages m LEFT JOIN message_attachments a ON a.message_id = m.id
                WHERE m.match_id = :match AND m.deleted_at IS NULL
                  AND (CAST(:before AS timestamptz) IS NULL OR m.created_at < :before)
                ORDER BY m.created_at DESC, m.id DESC
                LIMIT :limit""",
                new MapSqlParameterSource("match", matchId)
                        .addValue("before", before == null ? null : Timestamp.from(before))
                        .addValue("limit", limit), ROW);
    }

    Optional<String> attachmentKey(UUID messageId) {
        return jdbc.queryForList("SELECT object_key FROM message_attachments WHERE message_id = :id",
                new MapSqlParameterSource("id", messageId), String.class).stream().findFirst();
    }

    /** Marks the other person's messages as read. Returns how many changed. */
    int markRead(UUID matchId, UUID readerId, Instant now) {
        return jdbc.update("""
                UPDATE messages SET read_at = :now
                 WHERE match_id = :match AND sender_id <> :reader AND read_at IS NULL""",
                new MapSqlParameterSource("match", matchId).addValue("reader", readerId)
                        .addValue("now", Timestamp.from(now)));
    }

    record Summary(MessageRow lastMessage, int unread) {
    }

    /** Last message and the reader's unread count for each conversation. */
    Map<UUID, Summary> summaries(UUID readerId, Collection<UUID> matchIds) {
        Map<UUID, Summary> result = new HashMap<>();
        if (matchIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT DISTINCT ON (m.match_id) %s,
                       (SELECT count(*) FROM messages u
                         WHERE u.match_id = m.match_id AND u.sender_id <> :reader
                           AND u.read_at IS NULL AND u.deleted_at IS NULL) AS unread
                  FROM messages m LEFT JOIN message_attachments a ON a.message_id = m.id
                 WHERE m.match_id IN (:matches) AND m.deleted_at IS NULL
                 ORDER BY m.match_id, m.created_at DESC, m.id DESC""".formatted(MESSAGE_COLUMNS),
                new MapSqlParameterSource("reader", readerId).addValue("matches", matchIds),
                rs -> {
                    MessageRow row = ROW.mapRow(rs, 0);
                    result.put(row.matchId(), new Summary(row, rs.getInt("unread")));
                });
        return result;
    }


    record ReactionRow(UUID messageId, UUID userId, String emoji) {
    }

    /** Reactions on these messages, oldest first, grouped by message. */
    Map<UUID, List<ReactionRow>> reactions(Collection<UUID> messageIds) {
        Map<UUID, List<ReactionRow>> result = new HashMap<>();
        if (messageIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT message_id, user_id, emoji FROM message_reactions
                 WHERE message_id IN (:ids) ORDER BY created_at""",
                new MapSqlParameterSource("ids", messageIds), rs -> {
                    ReactionRow row = new ReactionRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getString(3));
                    result.computeIfAbsent(row.messageId(), k -> new ArrayList<>()).add(row);
                });
        return result;
    }

    Optional<String> reaction(UUID messageId, UUID userId) {
        return jdbc.queryForList("SELECT emoji FROM message_reactions WHERE message_id = :m AND user_id = :u",
                new MapSqlParameterSource("m", messageId).addValue("u", userId), String.class).stream().findFirst();
    }

    /** Adds the person's reaction, or replaces the one they left before. */
    void saveReaction(UUID messageId, UUID userId, String emoji, Instant now) {
        jdbc.update("""
                INSERT INTO message_reactions (message_id, user_id, emoji, created_at)
                VALUES (:m, :u, :emoji, :now)
                ON CONFLICT (message_id, user_id) DO UPDATE SET emoji = EXCLUDED.emoji, created_at = EXCLUDED.created_at""",
                new MapSqlParameterSource("m", messageId).addValue("u", userId).addValue("emoji", emoji)
                        .addValue("now", Timestamp.from(now)));
    }

    boolean deleteReaction(UUID messageId, UUID userId) {
        return jdbc.update("DELETE FROM message_reactions WHERE message_id = :m AND user_id = :u",
                new MapSqlParameterSource("m", messageId).addValue("u", userId)) == 1;
    }

    record Icebreaker(UUID id, String text, String category) {
    }

    List<Icebreaker> randomIcebreakers(int count) {
        return jdbc.query("""
                SELECT id, text, category FROM icebreaker_questions WHERE active ORDER BY random() LIMIT :count""",
                new MapSqlParameterSource("count", count),
                (rs, i) -> new Icebreaker(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
    }

    record IcebreakerAdminRow(UUID id, String text, String category, boolean active) {
    }

    List<IcebreakerAdminRow> allIcebreakers() {
        return jdbc.query("SELECT id, text, category, active FROM icebreaker_questions ORDER BY category, text",
                new MapSqlParameterSource(), (rs, i) -> new IcebreakerAdminRow(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getString(3), rs.getBoolean(4)));
    }

    UUID insertIcebreaker(String text, String category, boolean active, UUID adminId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO icebreaker_questions (id, text, category, active, created_by)
                VALUES (:id, :text, :category, :active, :admin)""",
                new MapSqlParameterSource("id", id).addValue("text", text).addValue("category", category)
                        .addValue("active", active).addValue("admin", adminId));
        return id;
    }

    boolean updateIcebreaker(UUID id, String text, String category, boolean active) {
        return jdbc.update("""
                UPDATE icebreaker_questions SET text = :text, category = :category, active = :active, updated_at = now()
                 WHERE id = :id""",
                new MapSqlParameterSource("id", id).addValue("text", text).addValue("category", category)
                        .addValue("active", active)) == 1;
    }

    Optional<String> activeIcebreakerText(UUID id) {
        return jdbc.queryForList("SELECT text FROM icebreaker_questions WHERE id = :id AND active",
                new MapSqlParameterSource("id", id), String.class).stream().findFirst();
    }

    private static final RowMapper<MessageRow> ROW = (rs, i) -> {
        Timestamp read = rs.getTimestamp("read_at");
        Integer durationMs = rs.getObject("duration_ms", Integer.class);
        Integer width = rs.getObject("width", Integer.class);
        Integer height = rs.getObject("height", Integer.class);
        return new MessageRow(rs.getObject("id", UUID.class), rs.getObject("match_id", UUID.class),
                rs.getObject("sender_id", UUID.class), rs.getString("type"), rs.getString("body"),
                rs.getObject("icebreaker_id", UUID.class), rs.getObject("client_message_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(), read == null ? null : read.toInstant(), rs.getString("context"),
                durationMs, width, height);
    };
}
