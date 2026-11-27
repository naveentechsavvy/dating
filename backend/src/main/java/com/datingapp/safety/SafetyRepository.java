package com.datingapp.safety;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code blocks} and {@code reports}, owned by this module. */
@Repository
class SafetyRepository {

    private final NamedParameterJdbcTemplate jdbc;

    SafetyRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean userExists(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND status <> 'DELETED')",
                new MapSqlParameterSource("id", userId), Boolean.class));
    }

    void block(UUID blocker, UUID blocked, Instant now) {
        jdbc.update("""
                INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (:blocker, :blocked, :now)
                ON CONFLICT (blocker_id, blocked_id) DO NOTHING""",
                new MapSqlParameterSource("blocker", blocker).addValue("blocked", blocked)
                        .addValue("now", Timestamp.from(now)));
    }

    boolean unblock(UUID blocker, UUID blocked) {
        return jdbc.update("DELETE FROM blocks WHERE blocker_id = :blocker AND blocked_id = :blocked",
                new MapSqlParameterSource("blocker", blocker).addValue("blocked", blocked)) == 1;
    }

    record BlockedUser(UUID userId, String displayName, Instant blockedAt) {
    }

    /** People the user blocked, newest first. Only the name is shown, so they can recognise who to unblock. */
    List<BlockedUser> blockedBy(UUID blocker) {
        return jdbc.query("""
                SELECT b.blocked_id, COALESCE(p.display_name, 'Deleted account') AS name, b.created_at
                  FROM blocks b LEFT JOIN user_profiles p ON p.user_id = b.blocked_id
                 WHERE b.blocker_id = :blocker
                 ORDER BY b.created_at DESC""", new MapSqlParameterSource("blocker", blocker),
                (rs, i) -> new BlockedUser(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getTimestamp(3).toInstant()));
    }

    record ReportedMessage(UUID senderId, String type, String body, Instant createdAt) {
    }

    /** A message the reporter can see: it is in one of the reporter's matches. */
    Optional<ReportedMessage> messageVisibleTo(UUID messageId, UUID reporter) {
        return jdbc.query("""
                SELECT m.sender_id, m.type, m.body, m.created_at
                  FROM messages m JOIN matches mt ON mt.id = m.match_id
                 WHERE m.id = :message AND (mt.user_low_id = :reporter OR mt.user_high_id = :reporter)""",
                new MapSqlParameterSource("message", messageId).addValue("reporter", reporter),
                (rs, i) -> new ReportedMessage(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant())).stream().findFirst();
    }

    /** Profile text at report time, kept as evidence in case it is edited or deleted later. */
    Optional<String> profileSnapshotJson(UUID userId) {
        return jdbc.queryForList("""
                SELECT json_build_object('displayName', display_name, 'bio', bio, 'profession', profession,
                                         'education', education)::text
                  FROM user_profiles WHERE user_id = :user""",
                new MapSqlParameterSource("user", userId), String.class).stream().findFirst();
    }

    record ReportRow(UUID id, UUID reporterId, UUID reportedUserId, String reportedName, UUID messageId,
                     String reason, String details, String evidenceJson, String status, UUID assignedAdminId,
                     String assignedAdminEmail, Instant createdAt, Instant resolvedAt) {
    }

    private static final String REPORT_SELECT = """
            SELECT r.id, r.reporter_id, r.reported_user_id, p.display_name, r.message_id, r.reason, r.details,
                   r.evidence_snapshot::text AS evidence, r.status, r.assigned_admin_id, a.email, r.created_at,
                   r.resolved_at
              FROM reports r
              LEFT JOIN user_profiles p ON p.user_id = r.reported_user_id
              LEFT JOIN admin_users a ON a.id = r.assigned_admin_id
            """;

    private static final org.springframework.jdbc.core.RowMapper<ReportRow> REPORT_ROW = (rs, i) -> {
        Timestamp resolved = rs.getTimestamp("resolved_at");
        return new ReportRow(rs.getObject("id", UUID.class), rs.getObject("reporter_id", UUID.class),
                rs.getObject("reported_user_id", UUID.class), rs.getString("display_name"),
                rs.getObject("message_id", UUID.class), rs.getString("reason"), rs.getString("details"),
                rs.getString("evidence"), rs.getString("status"), rs.getObject("assigned_admin_id", UUID.class),
                rs.getString("email"), rs.getTimestamp("created_at").toInstant(),
                resolved == null ? null : resolved.toInstant());
    };

    /** Oldest first, so the queue is worked in order. {@code status} null means all. */
    List<ReportRow> reports(String status, int limit, int offset) {
        return jdbc.query(REPORT_SELECT + """
                 WHERE CAST(:status AS text) IS NULL OR r.status = :status
                 ORDER BY r.created_at LIMIT :limit OFFSET :offset""",
                new MapSqlParameterSource("status", status).addValue("limit", limit).addValue("offset", offset),
                REPORT_ROW);
    }

    Optional<ReportRow> report(UUID id) {
        return jdbc.query(REPORT_SELECT + " WHERE r.id = :id", new MapSqlParameterSource("id", id), REPORT_ROW)
                .stream().findFirst();
    }

    int countReports(String status) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM reports WHERE CAST(:status AS text) IS NULL OR status = :status",
                new MapSqlParameterSource("status", status), Integer.class);
        return n == null ? 0 : n;
    }

    int countReportsAgainst(UUID userId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM reports WHERE reported_user_id = :u",
                new MapSqlParameterSource("u", userId), Integer.class);
        return n == null ? 0 : n;
    }

    boolean assign(UUID reportId, UUID adminId, Instant now) {
        return jdbc.update("""
                UPDATE reports SET assigned_admin_id = :admin, status = 'IN_REVIEW', updated_at = :now
                 WHERE id = :id AND status IN ('OPEN', 'IN_REVIEW')""",
                new MapSqlParameterSource("id", reportId).addValue("admin", adminId)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    boolean close(UUID reportId, UUID adminId, String status, Instant now) {
        return jdbc.update("""
                UPDATE reports SET status = :status, assigned_admin_id = :admin, resolved_at = :now, updated_at = :now
                 WHERE id = :id AND status IN ('OPEN', 'IN_REVIEW')""",
                new MapSqlParameterSource("id", reportId).addValue("admin", adminId).addValue("status", status)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    void insertModerationAction(UUID reportId, UUID targetUserId, UUID adminId, String action, String note,
                                Instant now) {
        jdbc.update("""
                INSERT INTO moderation_actions (report_id, target_user_id, admin_id, action, note, created_at)
                VALUES (:report, :target, :admin, :action, :note, :now)""",
                new MapSqlParameterSource("report", reportId).addValue("target", targetUserId)
                        .addValue("admin", adminId).addValue("action", action).addValue("note", note)
                        .addValue("now", Timestamp.from(now)));
    }

    List<SafetyService.ModerationEntry> moderationHistory(UUID userId) {
        return jdbc.query("""
                SELECT m.id, m.report_id, m.action, m.note, a.email, m.created_at
                  FROM moderation_actions m LEFT JOIN admin_users a ON a.id = m.admin_id
                 WHERE m.target_user_id = :u ORDER BY m.created_at DESC""", new MapSqlParameterSource("u", userId),
                (rs, i) -> new SafetyService.ModerationEntry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()));
    }

    UUID insertReport(UUID reporter, UUID reported, UUID messageId, String reason, String details,
                      String evidenceJson, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO reports (id, reporter_id, reported_user_id, message_id, reason, details,
                                     evidence_snapshot, created_at, updated_at)
                VALUES (:id, :reporter, :reported, :message, :reason, :details, CAST(:evidence AS jsonb), :now, :now)""",
                new MapSqlParameterSource("id", id).addValue("reporter", reporter).addValue("reported", reported)
                        .addValue("message", messageId).addValue("reason", reason).addValue("details", details)
                        .addValue("evidence", evidenceJson).addValue("now", Timestamp.from(now)));
        return id;
    }
}
