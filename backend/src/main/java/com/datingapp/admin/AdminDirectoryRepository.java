package com.datingapp.admin;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only queries for the admin panel across modules (dashboard counts, user search). Like the explore
 * read model, this is a documented exception to table ownership: it never writes.
 */
@Repository
class AdminDirectoryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    AdminDirectoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Stats(int totalUsers, int activeUsers, int pendingVerificationAccounts, int suspendedUsers, int bannedUsers,
                 int newUsersLast7Days, int completeProfiles, int pendingSelfieReviews, int openReports,
                 int matchesLast7Days, int messagesLast24Hours) {
    }

    record DayCount(LocalDate date, int count) {
    }

    Stats stats(Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("now", Timestamp.from(now));
        return jdbc.queryForObject("""
                SELECT
                  (SELECT count(*) FROM users WHERE status <> 'DELETED') AS total,
                  (SELECT count(*) FROM users WHERE status = 'ACTIVE') AS active,
                  (SELECT count(*) FROM users WHERE status = 'PENDING_VERIFICATION') AS pending,
                  (SELECT count(*) FROM users WHERE status = 'SUSPENDED') AS suspended,
                  (SELECT count(*) FROM users WHERE status = 'BANNED') AS banned,
                  (SELECT count(*) FROM users WHERE status <> 'DELETED'
                      AND created_at >= CAST(:now AS timestamptz) - INTERVAL '7 days') AS new7,
                  (SELECT count(*) FROM user_profiles WHERE profile_completed_at IS NOT NULL) AS complete,
                  (SELECT count(*) FROM verification_requests WHERE status = 'PENDING') AS selfies,
                  (SELECT count(*) FROM reports WHERE status IN ('OPEN', 'IN_REVIEW')) AS reports,
                  (SELECT count(*) FROM matches WHERE created_at >= CAST(:now AS timestamptz) - INTERVAL '7 days') AS matches7,
                  (SELECT count(*) FROM messages WHERE created_at >= CAST(:now AS timestamptz) - INTERVAL '24 hours') AS messages24
                """, p, (rs, i) -> new Stats(rs.getInt("total"), rs.getInt("active"), rs.getInt("pending"),
                rs.getInt("suspended"), rs.getInt("banned"), rs.getInt("new7"), rs.getInt("complete"),
                rs.getInt("selfies"), rs.getInt("reports"), rs.getInt("matches7"), rs.getInt("messages24")));
    }

    /** Activity counts behind the automatic "flagged accounts" rules. */
    record FlagCounts(UUID id, String email, String phone, String displayName, String status, int likesLastHour,
                      int reportersLast30Days, int hurtfulMessagesLast7Days, int sameMessageMatches24h) {
    }

    /**
     * Accounts (not banned or deleted) with at least one count at or over its threshold. Thresholds are
     * passed in so the rules live in one place ({@code AdminOperationsService}).
     */
    List<FlagCounts> flagCounts(Instant now, int likesPerHour, int reporters, int hurtfulMessages, int sameMessage) {
        return jdbc.query("""
                WITH likes AS (
                    SELECT swiper_id AS user_id, count(*) AS n FROM swipes
                     WHERE action = 'LIKE' AND created_at >= CAST(:now AS timestamptz) - INTERVAL '1 hour'
                     GROUP BY swiper_id),
                reporters AS (
                    SELECT reported_user_id AS user_id, count(DISTINCT reporter_id) AS n FROM reports
                     WHERE created_at >= CAST(:now AS timestamptz) - INTERVAL '30 days'
                     GROUP BY reported_user_id),
                hurtful AS (
                    SELECT sender_id AS user_id, count(*) AS n FROM messages
                     WHERE flagged AND created_at >= CAST(:now AS timestamptz) - INTERVAL '7 days'
                     GROUP BY sender_id),
                repeated AS (
                    SELECT user_id, max(n) AS n FROM (
                        SELECT sender_id AS user_id, count(DISTINCT match_id) AS n FROM messages
                         WHERE type = 'TEXT' AND created_at >= CAST(:now AS timestamptz) - INTERVAL '24 hours'
                           AND length(body) >= 20
                         GROUP BY sender_id, lower(body)) per_text
                     GROUP BY user_id)
                SELECT u.id, u.email, u.phone_e164, p.display_name, u.status,
                       COALESCE(l.n, 0) AS likes, COALESCE(r.n, 0) AS reporters,
                       COALESCE(h.n, 0) AS hurtful, COALESCE(s.n, 0) AS repeated
                  FROM users u
                  LEFT JOIN user_profiles p ON p.user_id = u.id
                  LEFT JOIN likes l ON l.user_id = u.id
                  LEFT JOIN reporters r ON r.user_id = u.id
                  LEFT JOIN hurtful h ON h.user_id = u.id
                  LEFT JOIN repeated s ON s.user_id = u.id
                 WHERE u.status NOT IN ('BANNED', 'DELETED')
                   AND (COALESCE(l.n, 0) >= :likes OR COALESCE(r.n, 0) >= :reporters
                        OR COALESCE(h.n, 0) >= :hurtful OR COALESCE(s.n, 0) >= :same)
                 ORDER BY COALESCE(r.n, 0) DESC, COALESCE(h.n, 0) DESC, u.created_at DESC
                 LIMIT 200""",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("likes", likesPerHour)
                        .addValue("reporters", reporters).addValue("hurtful", hurtfulMessages)
                        .addValue("same", sameMessage),
                (rs, i) -> new FlagCounts(rs.getObject("id", UUID.class), rs.getString("email"),
                        rs.getString("phone_e164"), rs.getString("display_name"), rs.getString("status"),
                        rs.getInt("likes"), rs.getInt("reporters"), rs.getInt("hurtful"), rs.getInt("repeated")));
    }

    /** Sign-ups per UTC day for the last {@code days} days, including days with none. */
    List<DayCount> signupsPerDay(Instant now, int days) {
        return jdbc.query("""
                SELECT d::date AS day, count(u.id) AS n
                  FROM generate_series(CAST(:now AS timestamptz)::date - (:days - 1), CAST(:now AS timestamptz)::date,
                                       INTERVAL '1 day') d
                  LEFT JOIN users u ON (u.created_at AT TIME ZONE 'UTC')::date = d::date AND u.status <> 'DELETED'
                 GROUP BY d ORDER BY d""",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("days", days),
                (rs, i) -> new DayCount(rs.getObject("day", LocalDate.class), rs.getInt("n")));
    }

    record UserRow(UUID id, String email, String phone, String displayName, String status, boolean verified,
                   Instant createdAt, Instant lastLoginAt, int reportCount) {
    }

    private static final String USER_SELECT = """
            SELECT u.id, u.email, u.phone_e164, p.display_name, u.status, COALESCE(p.is_verified, false) AS verified,
                   u.created_at, u.last_login_at,
                   (SELECT count(*) FROM reports r WHERE r.reported_user_id = u.id) AS reports
              FROM users u LEFT JOIN user_profiles p ON p.user_id = u.id
            """;

    private static final String USER_FILTER = """
             WHERE u.status <> 'DELETED'
               AND (CAST(:status AS text) IS NULL OR u.status = :status)
               AND (CAST(:q AS text) IS NULL
                    OR u.email ILIKE '%' || :q || '%' OR u.phone_e164 LIKE '%' || :q || '%'
                    OR p.display_name ILIKE '%' || :q || '%' OR u.id::text = :q)
            """;

    /** Search by email, phone, name or exact id; newest accounts first. */
    List<UserRow> searchUsers(String query, String status, int limit, int offset) {
        return jdbc.query(USER_SELECT + USER_FILTER + " ORDER BY u.created_at DESC LIMIT :limit OFFSET :offset",
                userParams(query, status).addValue("limit", limit).addValue("offset", offset), (rs, i) -> userRow(rs));
    }

    int countUsers(String query, String status) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM users u LEFT JOIN user_profiles p ON p.user_id = u.id"
                + USER_FILTER, userParams(query, status), Integer.class);
        return n == null ? 0 : n;
    }

    Optional<UserRow> user(UUID id) {
        return jdbc.query(USER_SELECT + " WHERE u.id = :id", new MapSqlParameterSource("id", id),
                (rs, i) -> userRow(rs)).stream().findFirst();
    }

    record ProfileRow(String displayName, LocalDate birthDate, String gender, String bio, String city,
                      String visibility) {
    }

    Optional<ProfileRow> profile(UUID userId) {
        return jdbc.query("""
                SELECT display_name, birth_date, gender, bio, city, visibility FROM user_profiles WHERE user_id = :u""",
                new MapSqlParameterSource("u", userId),
                (rs, i) -> new ProfileRow(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6))).stream().findFirst();
    }

    private static MapSqlParameterSource userParams(String query, String status) {
        String q = query == null || query.isBlank() ? null : query.strip();
        return new MapSqlParameterSource("q", q).addValue("status", status);
    }

    private static UserRow userRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp last = rs.getTimestamp("last_login_at");
        return new UserRow(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("phone_e164"),
                rs.getString("display_name"), rs.getString("status"), rs.getBoolean("verified"),
                rs.getTimestamp("created_at").toInstant(), last == null ? null : last.toInstant(),
                rs.getInt("reports"));
    }
}
