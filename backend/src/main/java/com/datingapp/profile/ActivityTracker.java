package com.datingapp.profile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Records when each person last used the app, for the "Active today" label. Called on every authenticated
 * request, so writes are throttled: at most one per person every {@link #MIN_INTERVAL} per server.
 * Only the time is kept, never what the person did.
 */
@Component
public class ActivityTracker {

    static final Duration MIN_INTERVAL = Duration.ofMinutes(5);
    private static final int MAX_TRACKED = 100_000;
    private static final Logger log = LoggerFactory.getLogger(ActivityTracker.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final Map<UUID, Instant> lastWrite = new ConcurrentHashMap<>();

    ActivityTracker(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public void touch(UUID userId) {
        Instant now = clock.instant();
        Instant previous = lastWrite.get(userId);
        if (previous != null && previous.plus(MIN_INTERVAL).isAfter(now)) {
            return;
        }
        if (lastWrite.size() > MAX_TRACKED) {
            lastWrite.clear(); // bounded memory; the worst case is one extra write per person
        }
        try {
            int updated = jdbc.update("UPDATE user_profiles SET last_active_at = :now WHERE user_id = :u",
                    new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now)));
            // Remembered only once a profile exists, so a brand-new profile is marked active right away.
            if (updated > 0) {
                lastWrite.put(userId, now);
            }
        } catch (DataAccessException e) {
            // Activity is best effort: it must never fail the request it rides on.
            log.warn("Could not record activity", e);
        }
    }
}
