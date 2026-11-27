package com.datingapp.explore;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Read model for discovery: one SQL query over profiles, preferences, accounts, swipes, blocks and matches,
 * so filtering happens in the database (with the PostGIS distance index) instead of in memory.
 * Like {@code VisibilityPolicy}, this is a documented read-only exception to module table ownership.
 */
@Repository
class CandidateRepository {

    private static final String CARD_COLUMNS = """
            p.user_id, p.display_name, p.birth_date, p.gender, p.bio, p.education, p.profession,
            p.relationship_goal, p.city, p.show_age, p.show_distance, p.is_verified,
            CASE WHEN p.show_activity THEN p.last_active_at END AS last_active_at,
            p.boost_until""";

    // "Hide me from my contacts", in both directions: neither person hid the other's verified phone number.
    private static final String NOT_HIDDEN_CONTACTS = """
            NOT EXISTS (SELECT 1 FROM hidden_contacts hc JOIN users cu ON cu.phone_hash = hc.phone_hash
                         WHERE (hc.user_id = :viewer AND cu.id = p.user_id)
                            OR (hc.user_id = p.user_id AND cu.id = :viewer))""";

    private static final String NOT_BLOCKED = """
            NOT EXISTS (SELECT 1 FROM blocks b
                         WHERE (b.blocker_id = :viewer AND b.blocked_id = p.user_id)
                            OR (b.blocker_id = p.user_id AND b.blocked_id = :viewer))""";

    private final NamedParameterJdbcTemplate jdbc;

    CandidateRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The viewer's own profile and preferences. */
    record Viewer(UUID userId, String gender, LocalDate birthDate, String relationshipGoal, boolean complete,
                  boolean hasLocation, int minAge, int maxAge, int maxDistanceKm, List<String> interestedIn,
                  List<String> relationshipGoals) {
    }

    record CandidateRow(UUID userId, String displayName, LocalDate birthDate, String gender, String bio,
                        String education, String profession, String relationshipGoal, String city,
                        boolean showAge, boolean showDistance, boolean verified, Double distanceMeters,
                        Instant lastActiveAt, Instant boostUntil) {
    }

    record InterestTag(long id, String name) {
    }

    Optional<Viewer> findViewer(UUID viewerId) {
        return jdbc.query("""
                SELECT p.gender, p.birth_date, p.relationship_goal,
                       p.profile_completed_at IS NOT NULL AS complete, p.location IS NOT NULL AS has_location,
                       pr.min_age, pr.max_age, pr.max_distance_km,
                       array_to_string(pr.interested_in, ',') AS interested_in,
                       array_to_string(pr.relationship_goals, ',') AS goals
                  FROM user_profiles p
                  LEFT JOIN user_preferences pr ON pr.user_id = p.user_id
                 WHERE p.user_id = :viewer""", new MapSqlParameterSource("viewer", viewerId),
                (rs, i) -> new Viewer(viewerId, rs.getString("gender"), rs.getObject("birth_date", LocalDate.class),
                        rs.getString("relationship_goal"), rs.getBoolean("complete"), rs.getBoolean("has_location"),
                        rs.getInt("min_age"), rs.getInt("max_age"), rs.getInt("max_distance_km"),
                        split(rs.getString("interested_in")), split(rs.getString("goals")))).stream().findFirst();
    }

    /**
     * People the viewer can be shown: active, complete and public, within both people's distance limits,
     * matching both people's gender and age preferences and the viewer's relationship goals, and not
     * already swiped, matched (or unmatched) or blocked. Nearest first.
     */
    List<CandidateRow> search(Viewer viewer, int viewerAge, LocalDate today, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("viewer", viewer.userId())
                .addValue("maxKm", viewer.maxDistanceKm())
                .addValue("genders", String.join(",", viewer.interestedIn()))
                .addValue("goals", String.join(",", viewer.relationshipGoals()))
                .addValue("minAge", viewer.minAge())
                .addValue("maxAge", viewer.maxAge())
                .addValue("viewerAge", viewerAge)
                .addValue("today", today)
                .addValue("limit", limit);
        return jdbc.query("""
                WITH v AS (SELECT location, gender FROM user_profiles WHERE user_id = :viewer)
                SELECT %s, ST_Distance(p.location, v.location) AS distance_m
                  FROM user_profiles p
                  CROSS JOIN v
                  JOIN users u ON u.id = p.user_id AND u.status = 'ACTIVE'
                  JOIN user_preferences cp ON cp.user_id = p.user_id
                 WHERE p.user_id <> :viewer
                   AND p.profile_completed_at IS NOT NULL
                   AND p.visibility = 'PUBLIC'
                   AND p.location IS NOT NULL
                   AND ST_DWithin(p.location, v.location, LEAST(:maxKm, cp.max_distance_km) * 1000.0)
                   AND p.gender = ANY (string_to_array(:genders, ','))
                   AND v.gender = ANY (cp.interested_in)
                   AND date_part('year', age(CAST(:today AS date), p.birth_date)) BETWEEN :minAge AND :maxAge
                   AND :viewerAge BETWEEN cp.min_age AND cp.max_age
                   AND (:goals = '' OR p.relationship_goal = ANY (string_to_array(:goals, ',')))
                   AND NOT EXISTS (SELECT 1 FROM swipes s WHERE s.swiper_id = :viewer AND s.target_id = p.user_id)
                   AND NOT EXISTS (SELECT 1 FROM matches m
                                    WHERE m.user_low_id = LEAST(CAST(:viewer AS uuid), p.user_id)
                                      AND m.user_high_id = GREATEST(CAST(:viewer AS uuid), p.user_id))
                   AND %s
                   AND %s
                 ORDER BY distance_m
                 LIMIT :limit""".formatted(CARD_COLUMNS, NOT_BLOCKED, NOT_HIDDEN_CONTACTS), params, ROW);
    }

    /**
     * Specific people for cards (likes, matches, daily picks, a profile page), with distance from the viewer.
     * Always excludes inactive accounts and blocks. With {@code discoverableOnly}, also requires a complete,
     * public profile the viewer hasn't swiped yet (used for daily picks, which may be hours old).
     */
    Map<UUID, CandidateRow> findByIds(UUID viewerId, Collection<UUID> ids, boolean discoverableOnly) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String discoverable = discoverableOnly ? """
                AND p.profile_completed_at IS NOT NULL AND p.visibility = 'PUBLIC'
                AND NOT EXISTS (SELECT 1 FROM swipes s WHERE s.swiper_id = :viewer AND s.target_id = p.user_id)
                """ + " AND " + NOT_HIDDEN_CONTACTS
                : "";
        List<CandidateRow> rows = jdbc.query("""
                WITH v AS (SELECT location FROM user_profiles WHERE user_id = :viewer)
                SELECT %s, ST_Distance(p.location, v.location) AS distance_m
                  FROM user_profiles p
                  LEFT JOIN v ON TRUE
                  JOIN users u ON u.id = p.user_id AND u.status = 'ACTIVE'
                 WHERE p.user_id IN (:ids) AND %s %s""".formatted(CARD_COLUMNS, NOT_BLOCKED, discoverable),
                new MapSqlParameterSource("viewer", viewerId).addValue("ids", ids), ROW);
        Map<UUID, CandidateRow> byId = new LinkedHashMap<>();
        rows.forEach(r -> byId.put(r.userId(), r));
        return byId;
    }

    /** Interests per user, alphabetical. */
    Map<UUID, List<InterestTag>> interestsOf(Collection<UUID> userIds) {
        Map<UUID, List<InterestTag>> result = new LinkedHashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT ui.user_id, i.id, i.name FROM user_interests ui
                  JOIN interests i ON i.id = ui.interest_id
                 WHERE ui.user_id IN (:ids)
                 ORDER BY i.name""", new MapSqlParameterSource("ids", userIds),
                rs -> {
                    result.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.ArrayList<>())
                            .add(new InterestTag(rs.getLong(2), rs.getString(3)));
                });
        return result;
    }

    private static final RowMapper<CandidateRow> ROW = (rs, i) -> {
        double distance = rs.getDouble("distance_m");
        Double distanceMeters = rs.wasNull() ? null : distance; // must be checked right after reading it
        return new CandidateRow(rs.getObject("user_id", UUID.class), rs.getString("display_name"),
                rs.getObject("birth_date", LocalDate.class), rs.getString("gender"), rs.getString("bio"),
                rs.getString("education"), rs.getString("profession"), rs.getString("relationship_goal"),
                rs.getString("city"), rs.getBoolean("show_age"), rs.getBoolean("show_distance"),
                rs.getBoolean("is_verified"), distanceMeters,
                instant(rs.getTimestamp("last_active_at")), instant(rs.getTimestamp("boost_until")));
    };

    private static Instant instant(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static List<String> split(String csv) {
        return csv == null || csv.isBlank() ? List.of() : Arrays.asList(csv.split(","));
    }
}
