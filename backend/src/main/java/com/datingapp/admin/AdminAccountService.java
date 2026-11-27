package com.datingapp.admin;

import com.datingapp.auth.AdminTokenIssuer;
import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.common.ratelimit.RateLimiter;
import com.datingapp.user.PasswordPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Admin accounts ({@code admin_users}): sign-in, the first super admin, and managing other admins.
 *
 * <p>Roles: {@code SUPER_ADMIN} (everything, including admins, plans, bans and the audit log),
 * {@code MODERATOR} (verifications, reports, suspensions, content) and {@code SUPPORT} (read-only).
 */
@Service
public class AdminAccountService {

    public enum Role { SUPER_ADMIN, MODERATOR, SUPPORT }

    private static final Logger log = LoggerFactory.getLogger(AdminAccountService.class);
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int LOGIN_FAILURES_ALLOWED = 5;

    private final NamedParameterJdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final AdminTokenIssuer tokens;
    private final RateLimiter rateLimiter;
    private final AuditService audit;
    private final Clock clock;
    private final String bootstrapEmail;
    private final String bootstrapPassword;
    private final String timingDummyHash;

    AdminAccountService(NamedParameterJdbcTemplate jdbc, PasswordEncoder encoder, AdminTokenIssuer tokens,
                        RateLimiter rateLimiter, AuditService audit, Clock clock,
                        @Value("${app.admin.bootstrap-email:}") String bootstrapEmail,
                        @Value("${app.admin.bootstrap-password:}") String bootstrapPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.tokens = tokens;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.clock = clock;
        this.bootstrapEmail = bootstrapEmail;
        this.bootstrapPassword = bootstrapPassword;
        this.timingDummyHash = encoder.encode("timing-equaliser-not-a-real-password-2");
    }

    public record AdminView(UUID id, String email, String displayName, Role role, String status, Instant lastLoginAt,
                            Instant createdAt) {
    }

    public record LoginResult(String accessToken, Instant expiresAt, AdminView admin) {
    }

    private record Row(AdminView view, String passwordHash) {
    }

    /**
     * Creates the first SUPER_ADMIN from {@code ADMIN_BOOTSTRAP_EMAIL} / {@code ADMIN_BOOTSTRAP_PASSWORD}, but only
     * while no admin exists at all. After that, admins are created in the admin panel.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrapFirstAdmin() {
        if (bootstrapEmail.isBlank() || bootstrapPassword.isBlank() || count() > 0) {
            return;
        }
        PasswordPolicy.validate(bootstrapPassword, "ADMIN_BOOTSTRAP_PASSWORD");
        insert(bootstrapEmail, "Administrator", Role.SUPER_ADMIN, bootstrapPassword);
        log.info("Created the first super admin {} from ADMIN_BOOTSTRAP_EMAIL", bootstrapEmail.toLowerCase(Locale.ROOT));
    }

    @Transactional
    public LoginResult login(String rawEmail, String password, String ip) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        rateLimiter.checkNotExceeded("admin-login-fail", email, LOGIN_FAILURES_ALLOWED);
        rateLimiter.consume("admin-login-ip", ip, 30, LOGIN_WINDOW);
        Optional<Row> found = find("email = :v", email);
        boolean ok = encoder.matches(password == null ? "" : password,
                found.map(Row::passwordHash).orElse(timingDummyHash))
                && found.isPresent() && "ACTIVE".equals(found.get().view().status());
        if (!ok) {
            rateLimiter.record("admin-login-fail", email, LOGIN_WINDOW);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "The email or password is incorrect.");
        }
        rateLimiter.reset("admin-login-fail", email);
        AdminView admin = found.get().view();
        jdbc.update("UPDATE admin_users SET last_login_at = :now WHERE id = :id",
                new MapSqlParameterSource("id", admin.id()).addValue("now", Timestamp.from(clock.instant())));
        audit.record(admin.id(), "ADMIN_LOGIN", "ADMIN", admin.id(), Map.of(), ip);
        AdminTokenIssuer.AdminToken token = tokens.issue(admin.id(), admin.role().name());
        return new LoginResult(token.accessToken(), token.expiresAt(), admin);
    }

    /** The signed-in admin. Disabled admins are refused even if their token has not expired yet. */
    @Transactional(readOnly = true)
    public AdminView requireActive(UUID adminId) {
        AdminView admin = find("id = :v", adminId).map(Row::view)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
        if (!"ACTIVE".equals(admin.status())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This admin account is disabled.");
        }
        return admin;
    }

    @Transactional(readOnly = true)
    public List<AdminView> list() {
        return jdbc.query("SELECT * FROM admin_users ORDER BY created_at", new MapSqlParameterSource(),
                (rs, i) -> ROW.mapRow(rs, i).view());
    }

    @Transactional
    public AdminView create(UUID actorId, String email, String displayName, Role role, String password, String ip) {
        PasswordPolicy.validate(password, "password");
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (find("email = :v", normalized).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT, "An admin with this email already exists.");
        }
        UUID id = insert(normalized, displayName.trim(), role, password);
        audit.record(actorId, "ADMIN_CREATED", "ADMIN", id, Map.of("email", normalized, "role", role.name()), ip);
        return find("id = :v", id).orElseThrow().view();
    }

    /** Changes role and/or status. There must always be at least one active super admin. */
    @Transactional
    public AdminView update(UUID actorId, UUID adminId, Role role, boolean active, String ip) {
        AdminView current = find("id = :v", adminId).map(Row::view)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (actorId.equals(adminId) && (!active || role != current.role())) {
            throw new ValidationException(new ApiError.FieldViolation("role",
                    "You can't change your own role or disable yourself."));
        }
        boolean removesSuperAdmin = current.role() == Role.SUPER_ADMIN && (role != Role.SUPER_ADMIN || !active);
        if (removesSuperAdmin && activeSuperAdmins() <= 1) {
            throw new ApiException(ErrorCode.CONFLICT, "There must always be at least one active super admin.");
        }
        jdbc.update("""
                UPDATE admin_users SET role = :role, status = :status, updated_at = now(), version = version + 1
                 WHERE id = :id""",
                new MapSqlParameterSource("id", adminId).addValue("role", role.name())
                        .addValue("status", active ? "ACTIVE" : "DISABLED"));
        audit.record(actorId, "ADMIN_UPDATED", "ADMIN", adminId,
                Map.of("role", role.name(), "status", active ? "ACTIVE" : "DISABLED"), ip);
        return find("id = :v", adminId).orElseThrow().view();
    }

    private UUID insert(String email, String displayName, Role role, String password) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO admin_users (id, email, password_hash, display_name, role)
                VALUES (:id, :email, :hash, :name, :role)""",
                new MapSqlParameterSource("id", id).addValue("email", email.toLowerCase(Locale.ROOT))
                        .addValue("hash", encoder.encode(password)).addValue("name", displayName)
                        .addValue("role", role.name()));
        return id;
    }

    private int count() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM admin_users", new MapSqlParameterSource(), Integer.class);
        return n == null ? 0 : n;
    }

    private int activeSuperAdmins() {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM admin_users WHERE role = 'SUPER_ADMIN' AND status = 'ACTIVE'",
                new MapSqlParameterSource(), Integer.class);
        return n == null ? 0 : n;
    }

    private Optional<Row> find(String condition, Object value) {
        return jdbc.query("SELECT * FROM admin_users WHERE " + condition, new MapSqlParameterSource("v", value), ROW)
                .stream().findFirst();
    }

    private static final RowMapper<Row> ROW = (rs, i) -> {
        Timestamp last = rs.getTimestamp("last_login_at");
        return new Row(new AdminView(rs.getObject("id", UUID.class), rs.getString("email"),
                rs.getString("display_name"), Role.valueOf(rs.getString("role")), rs.getString("status"),
                last == null ? null : last.toInstant(), rs.getTimestamp("created_at").toInstant()),
                rs.getString("password_hash"));
    };
}
