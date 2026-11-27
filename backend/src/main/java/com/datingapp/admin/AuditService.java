package com.datingapp.admin;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only audit log of admin actions ({@code audit_logs}). Entries are written in the same transaction
 * as the action, so an action and its audit record either both exist or neither does.
 */
@Service
public class AuditService {

    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper json;
    private final Clock clock;

    AuditService(NamedParameterJdbcTemplate jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    public record AuditEntry(long id, String actorType, UUID actorId, String actorEmail, String action,
                             String entityType, String entityId, String metadataJson, String ipAddress,
                             Instant createdAt) {
    }

    public record AuditPage(List<AuditEntry> items, int total) {
    }

    @Transactional
    public void record(UUID adminId, String action, String entityType, Object entityId, Map<String, ?> metadata,
                       String ip) {
        jdbc.update("""
                INSERT INTO audit_logs (actor_type, actor_id, action, entity_type, entity_id, metadata, ip_address,
                                        created_at)
                VALUES ('ADMIN', :actor, :action, :type, :entity, CAST(:meta AS jsonb), :ip, :now)""",
                new MapSqlParameterSource("actor", adminId).addValue("action", action).addValue("type", entityType)
                        .addValue("entity", entityId == null ? null : entityId.toString())
                        .addValue("meta", metadata == null || metadata.isEmpty() ? null : json.writeValueAsString(metadata))
                        .addValue("ip", ip).addValue("now", Timestamp.from(clock.instant())));
    }

    /** Newest first. {@code action} filters by exact action name when given. */
    @Transactional(readOnly = true)
    public AuditPage list(String action, int page, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("action", action == null || action.isBlank() ? null : action)
                .addValue("limit", size).addValue("offset", page * size);
        List<AuditEntry> items = jdbc.query("""
                SELECT l.id, l.actor_type, l.actor_id, a.email, l.action, l.entity_type, l.entity_id,
                       l.metadata::text AS metadata, l.ip_address, l.created_at
                  FROM audit_logs l LEFT JOIN admin_users a ON l.actor_type = 'ADMIN' AND a.id = l.actor_id
                 WHERE (CAST(:action AS text) IS NULL OR l.action = :action)
                 ORDER BY l.created_at DESC, l.id DESC
                 LIMIT :limit OFFSET :offset""", p,
                (rs, i) -> new AuditEntry(rs.getLong("id"), rs.getString("actor_type"),
                        rs.getObject("actor_id", UUID.class), rs.getString("email"), rs.getString("action"),
                        rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("metadata"),
                        rs.getString("ip_address"), rs.getTimestamp("created_at").toInstant()));
        Integer total = jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE CAST(:action AS text) IS NULL OR action = :action", p, Integer.class);
        return new AuditPage(items, total == null ? 0 : total);
    }
}
