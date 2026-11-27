package com.datingapp.matching;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Decides whether one user may see another, in one place for every module (profiles, cards, photos).
 *
 * <p>A viewer may see a target only if the target's account is active, the target's profile is complete,
 * and neither has blocked the other. On top of that, the target's profile visibility must be PUBLIC, or the
 * two must have an active match, or the target must have liked the viewer (so "likes you" can be shown).
 *
 * <p>This reads {@code users}, {@code user_profiles}, {@code blocks}, {@code matches} and {@code swipes} with
 * one SQL query. It is the documented read-side exception to "modules don't share tables": checking it
 * through four services would cost four round trips on every photo request.
 */
@Service
public class VisibilityPolicy {

    private final NamedParameterJdbcTemplate jdbc;

    VisibilityPolicy(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** How the viewer relates to a visible target. */
    public record Access(boolean matched, boolean likedViewer) {
    }

    /** Empty when the viewer may not see the target at all. */
    public Optional<Access> access(UUID viewerId, UUID targetId) {
        if (viewerId.equals(targetId)) {
            return Optional.of(new Access(false, false));
        }
        List<Access> rows = jdbc.query("""
                SELECT p.visibility,
                       EXISTS (SELECT 1 FROM matches m
                                WHERE m.user_low_id = LEAST(CAST(:v AS uuid), CAST(:t AS uuid))
                                  AND m.user_high_id = GREATEST(CAST(:v AS uuid), CAST(:t AS uuid))
                                  AND m.status = 'ACTIVE') AS matched,
                       EXISTS (SELECT 1 FROM swipes s
                                WHERE s.swiper_id = :t AND s.target_id = :v AND s.action = 'LIKE') AS liked_viewer
                  FROM users u
                  JOIN user_profiles p ON p.user_id = u.id
                 WHERE u.id = :t AND u.status = 'ACTIVE' AND p.profile_completed_at IS NOT NULL
                   AND NOT EXISTS (SELECT 1 FROM blocks b
                                    WHERE (b.blocker_id = :v AND b.blocked_id = :t)
                                       OR (b.blocker_id = :t AND b.blocked_id = :v))""",
                new MapSqlParameterSource("v", viewerId).addValue("t", targetId),
                (rs, i) -> {
                    boolean matched = rs.getBoolean("matched");
                    boolean liked = rs.getBoolean("liked_viewer");
                    boolean visible = "PUBLIC".equals(rs.getString("visibility")) || matched || liked;
                    return visible ? new Access(matched, liked) : null;
                });
        return rows.stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public boolean canView(UUID viewerId, UUID targetId) {
        return access(viewerId, targetId).isPresent();
    }

    /** Whether the user's own profile is complete, which is required to discover and like people. */
    public boolean hasCompleteProfile(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_profiles
                                WHERE user_id = :u AND profile_completed_at IS NOT NULL)""",
                new MapSqlParameterSource("u", userId), Boolean.class));
    }
}
