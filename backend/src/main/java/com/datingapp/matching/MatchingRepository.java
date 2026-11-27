package com.datingapp.matching;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Swipes and matches. Uses SQL directly because match pairs must be ordered the way PostgreSQL orders
 * UUIDs ({@code LEAST}/{@code GREATEST}), which differs from Java's {@code UUID.compareTo}.
 */
@Repository
class MatchingRepository {

    // Pair predicate for the canonical (low, high) order enforced by ck_matches_order.
    private static final String PAIR = """
            m.user_low_id = LEAST(CAST(:a AS uuid), CAST(:b AS uuid))
            AND m.user_high_id = GREATEST(CAST(:a AS uuid), CAST(:b AS uuid))""";

    private final NamedParameterJdbcTemplate jdbc;

    MatchingRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Serialises concurrent swipes between the same two people (in either direction) until the transaction
     * ends, so two simultaneous likes can't both miss each other and fail to create the match.
     */
    void lockPair(UUID a, UUID b) {
        jdbc.queryForList("""
                SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(
                    LEAST(CAST(:a AS uuid), CAST(:b AS uuid))::text
                    || GREATEST(CAST(:a AS uuid), CAST(:b AS uuid))::text, 0))) lock""", pair(a, b));
    }

    boolean swipeExists(UUID swiper, UUID target) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM swipes WHERE swiper_id = :a AND target_id = :b)",
                pair(swiper, target), Boolean.class));
    }

    int countLikesSince(UUID swiper, Instant since) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM swipes WHERE swiper_id = :a AND action = 'LIKE' AND created_at >= :since""",
                new MapSqlParameterSource("a", swiper).addValue("since", Timestamp.from(since)), Integer.class);
        return n == null ? 0 : n;
    }

    boolean hasLiked(UUID swiper, UUID target) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM swipes WHERE swiper_id = :a AND target_id = :b AND action = 'LIKE')",
                pair(swiper, target), Boolean.class));
    }

    int countSuperLikesSince(UUID swiper, Instant since) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM swipes WHERE swiper_id = :a AND is_super AND created_at >= :since""",
                new MapSqlParameterSource("a", swiper).addValue("since", Timestamp.from(since)), Integer.class);
        return n == null ? 0 : n;
    }

    /** A like's extras. All null/false for a pass or a plain like. */
    record LikeExtras(boolean superLike, String comment, UUID photoId, Long promptId) {

        static final LikeExtras NONE = new LikeExtras(false, null, null, null);
    }

    void insertSwipe(UUID swiper, UUID target, SwipeAction action, LikeExtras extras, Instant now) {
        jdbc.update("""
                INSERT INTO swipes (swiper_id, target_id, action, is_super, comment, comment_photo_id,
                                    comment_prompt_id, created_at)
                VALUES (:a, :b, :action, :super, :comment, :photo, :prompt, :now)""",
                pair(swiper, target).addValue("action", action.name()).addValue("now", Timestamp.from(now))
                        .addValue("super", extras.superLike()).addValue("comment", extras.comment())
                        .addValue("photo", extras.photoId()).addValue("prompt", extras.promptId()));
    }

    /** The likes between two people that carry a comment, oldest first, with the prompt each replied to (if any). */
    List<MatchingEvents.LikeNote> likeNotes(UUID a, UUID b) {
        return jdbc.query("""
                SELECT s.swiper_id, s.comment, p.text AS prompt
                  FROM swipes s
                  LEFT JOIN profile_prompts p ON p.id = s.comment_prompt_id
                 WHERE ((s.swiper_id = :a AND s.target_id = :b) OR (s.swiper_id = :b AND s.target_id = :a))
                   AND s.action = 'LIKE' AND s.comment IS NOT NULL
                 ORDER BY s.created_at""", pair(a, b),
                (rs, i) -> new MatchingEvents.LikeNote(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3)));
    }

    record LastSwipe(UUID targetId, SwipeAction action) {
    }

    /** The user's most recent swipe, locked so two undo taps can't both act on it. */
    Optional<LastSwipe> lockLastSwipe(UUID swiper) {
        return jdbc.query("""
                SELECT target_id, action FROM swipes WHERE swiper_id = :a
                 ORDER BY created_at DESC, id DESC LIMIT 1 FOR UPDATE""",
                new MapSqlParameterSource("a", swiper),
                (rs, i) -> new LastSwipe(rs.getObject(1, UUID.class), SwipeAction.valueOf(rs.getString(2))))
                .stream().findFirst();
    }

    void deletePass(UUID swiper, UUID target) {
        jdbc.update("DELETE FROM swipes WHERE swiper_id = :a AND target_id = :b AND action = 'PASS'",
                pair(swiper, target));
    }

    /** Whether {@code swiper} super liked {@code target}. */
    boolean superLiked(UUID swiper, UUID target) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM swipes WHERE swiper_id = :a AND target_id = :b AND is_super)",
                pair(swiper, target), Boolean.class));
    }

    /** Creates the match, or returns empty if the pair already has one. */
    Optional<UUID> createMatch(UUID a, UUID b, Instant now) {
        List<UUID> ids = jdbc.queryForList("""
                INSERT INTO matches (user_low_id, user_high_id, created_at, updated_at)
                VALUES (LEAST(CAST(:a AS uuid), CAST(:b AS uuid)), GREATEST(CAST(:a AS uuid), CAST(:b AS uuid)),
                        :now, :now)
                ON CONFLICT (user_low_id, user_high_id) DO NOTHING
                RETURNING id""", pair(a, b).addValue("now", Timestamp.from(now)), UUID.class);
        return ids.stream().findFirst();
    }

    Optional<UUID> activeMatchId(UUID a, UUID b) {
        return jdbc.queryForList("SELECT m.id FROM matches m WHERE " + PAIR + " AND m.status = 'ACTIVE'",
                pair(a, b), UUID.class).stream().findFirst();
    }

    Optional<UUID> otherInActiveMatch(UUID matchId, UUID userId) {
        return jdbc.queryForList("""
                SELECT CASE WHEN user_low_id = :user THEN user_high_id ELSE user_low_id END FROM matches
                 WHERE id = :id AND status = 'ACTIVE' AND (user_low_id = :user OR user_high_id = :user)""",
                new MapSqlParameterSource("id", matchId).addValue("user", userId), UUID.class).stream().findFirst();
    }

    /** Ends an active match the user is part of. Returns false if there is no such match. */
    boolean unmatch(UUID matchId, UUID userId, Instant now) {
        return jdbc.update("""
                UPDATE matches SET status = 'UNMATCHED', unmatched_by = :user, unmatched_at = :now, updated_at = :now
                 WHERE id = :id AND status = 'ACTIVE' AND (user_low_id = :user OR user_high_id = :user)""",
                new MapSqlParameterSource("id", matchId).addValue("user", userId)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    record MatchRow(UUID matchId, UUID otherUserId, Instant matchedAt) {
    }

    /** Active matches, newest first. Accounts that are no longer active, or blocked either way, are left out. */
    List<MatchRow> activeMatches(UUID userId) {
        return jdbc.query("""
                SELECT m.id, CASE WHEN m.user_low_id = :user THEN m.user_high_id ELSE m.user_low_id END AS other,
                       m.created_at
                  FROM matches m
                 WHERE (m.user_low_id = :user OR m.user_high_id = :user) AND m.status = 'ACTIVE'
                   AND EXISTS (SELECT 1 FROM users u
                                WHERE u.status = 'ACTIVE'
                                  AND u.id = CASE WHEN m.user_low_id = :user THEN m.user_high_id
                                                  ELSE m.user_low_id END)
                   AND NOT EXISTS (SELECT 1 FROM blocks b
                                    WHERE (b.blocker_id = m.user_low_id AND b.blocked_id = m.user_high_id)
                                       OR (b.blocker_id = m.user_high_id AND b.blocked_id = m.user_low_id))
                 ORDER BY m.created_at DESC""",
                new MapSqlParameterSource("user", userId),
                (rs, i) -> new MatchRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getTimestamp(3).toInstant()));
    }

    /** A like the user received: who, whether it was a Super Like, and its comment (if any). */
    record ReceivedLike(UUID fromUserId, boolean superLike, String comment, String context) {
    }

    /** People who liked the user and whom the user has not answered yet: Super Likes first, then newest first. */
    List<ReceivedLike> pendingLikesReceived(UUID userId) {
        return jdbc.query("""
                SELECT s.swiper_id, s.is_super, s.comment, s.comment_photo_id IS NOT NULL AS about_photo,
                       p.text AS prompt
                  FROM swipes s
                  LEFT JOIN profile_prompts p ON p.id = s.comment_prompt_id
                 WHERE s.target_id = :user AND s.action = 'LIKE'
                   AND NOT EXISTS (SELECT 1 FROM swipes mine
                                    WHERE mine.swiper_id = :user AND mine.target_id = s.swiper_id)
                 ORDER BY s.is_super DESC, s.created_at DESC""", new MapSqlParameterSource("user", userId),
                (rs, i) -> {
                    String prompt = rs.getString("prompt");
                    String context = prompt != null ? "Liked your prompt “" + prompt + "”"
                            : rs.getBoolean("about_photo") ? "Liked your photo" : null;
                    return new ReceivedLike(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getString(3), context);
                });
    }

    /** Of {@code candidates}, those who super liked the user (shown with a star in Discover). */
    List<UUID> superLikersAmong(UUID userId, java.util.Collection<UUID> candidates) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT swiper_id FROM swipes WHERE target_id = :user AND is_super AND swiper_id IN (:ids)""",
                new MapSqlParameterSource("user", userId).addValue("ids", candidates), UUID.class);
    }

    private static MapSqlParameterSource pair(UUID a, UUID b) {
        return new MapSqlParameterSource("a", a).addValue("b", b);
    }
}
