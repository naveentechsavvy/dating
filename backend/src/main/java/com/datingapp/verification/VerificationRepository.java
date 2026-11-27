package com.datingapp.verification;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code verification_requests}, plus the two verification columns of {@code user_profiles}
 * ({@code is_verified}, {@code verified_at}), which only this module writes.
 */
@Repository
class VerificationRepository {

    private static final String COLUMNS = """
            v.id, v.user_id, v.selfie_object_key, v.status, v.rejection_reason, v.reviewed_by, v.reviewed_at,
            v.created_at""";

    private final NamedParameterJdbcTemplate jdbc;

    VerificationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Request(UUID id, UUID userId, String selfieKey, String status, String rejectionReason, UUID reviewedBy,
                   Instant reviewedAt, Instant createdAt) {
    }

    boolean isVerified(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT COALESCE((SELECT is_verified FROM user_profiles WHERE user_id = :u), false)",
                new MapSqlParameterSource("u", userId), Boolean.class));
    }

    boolean hasPending(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM verification_requests WHERE user_id = :u AND status = 'PENDING')",
                new MapSqlParameterSource("u", userId), Boolean.class));
    }

    void insert(UUID id, UUID userId, String selfieKey, Instant now) {
        jdbc.update("""
                INSERT INTO verification_requests (id, user_id, selfie_object_key, status, created_at, updated_at)
                VALUES (:id, :u, :key, 'PENDING', :now, :now)""",
                new MapSqlParameterSource("id", id).addValue("u", userId).addValue("key", selfieKey)
                        .addValue("now", Timestamp.from(now)));
    }

    Optional<Request> latestFor(UUID userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM verification_requests v"
                        + " WHERE v.user_id = :u ORDER BY v.created_at DESC LIMIT 1",
                new MapSqlParameterSource("u", userId), ROW).stream().findFirst();
    }

    Optional<Request> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM verification_requests v WHERE v.id = :id",
                new MapSqlParameterSource("id", id), ROW).stream().findFirst();
    }

    /** Oldest first, so moderators work through the queue in order. */
    List<Request> byStatus(String status, int limit, int offset) {
        return jdbc.query("SELECT " + COLUMNS + " FROM verification_requests v WHERE v.status = :status"
                        + " ORDER BY v.created_at LIMIT :limit OFFSET :offset",
                new MapSqlParameterSource("status", status).addValue("limit", limit).addValue("offset", offset), ROW);
    }

    int countByStatus(String status) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM verification_requests WHERE status = :s",
                new MapSqlParameterSource("s", status), Integer.class);
        return n == null ? 0 : n;
    }

    /** Moves a PENDING request to a final status. Returns false if it was no longer pending. */
    boolean decide(UUID id, String status, String reason, UUID adminId, Instant now) {
        return jdbc.update("""
                UPDATE verification_requests
                   SET status = :status, rejection_reason = :reason, reviewed_by = :admin, reviewed_at = :now,
                       updated_at = :now
                 WHERE id = :id AND status = 'PENDING'""",
                new MapSqlParameterSource("id", id).addValue("status", status).addValue("reason", reason)
                        .addValue("admin", adminId).addValue("now", Timestamp.from(now))) == 1;
    }

    void setVerified(UUID userId, boolean verified, Instant now) {
        jdbc.update("""
                UPDATE user_profiles SET is_verified = CAST(:v AS boolean),
                       verified_at = CASE WHEN CAST(:v AS boolean) THEN CAST(:now AS timestamptz) END, updated_at = :now
                 WHERE user_id = :u""",
                new MapSqlParameterSource("u", userId).addValue("v", verified).addValue("now", Timestamp.from(now)));
    }

    List<String> selfieKeysOf(UUID userId) {
        return jdbc.queryForList("SELECT selfie_object_key FROM verification_requests WHERE user_id = :u",
                new MapSqlParameterSource("u", userId), String.class);
    }

    void deleteAllFor(UUID userId) {
        jdbc.update("DELETE FROM verification_requests WHERE user_id = :u", new MapSqlParameterSource("u", userId));
    }

    private static final RowMapper<Request> ROW = (rs, i) -> {
        Timestamp reviewed = rs.getTimestamp("reviewed_at");
        return new Request(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("selfie_object_key"), rs.getString("status"), rs.getString("rejection_reason"),
                rs.getObject("reviewed_by", UUID.class), reviewed == null ? null : reviewed.toInstant(),
                rs.getTimestamp("created_at").toInstant());
    };
}
