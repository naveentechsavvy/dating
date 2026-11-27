package com.datingapp.profile;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.premium.PremiumService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Boost (Premium): for {@link #LENGTH}, the person is shown first in other people's Discover feed.
 * Once every {@link #COOLDOWN}. It only changes ordering: every discovery rule (distance, age, gender,
 * blocks, hidden profiles) still applies.
 */
@Service
public class BoostService {

    static final Duration LENGTH = Duration.ofMinutes(30);
    static final Duration COOLDOWN = Duration.ofHours(24);

    private final NamedParameterJdbcTemplate jdbc;
    private final PremiumService premium;
    private final Clock clock;

    BoostService(NamedParameterJdbcTemplate jdbc, PremiumService premium, Clock clock) {
        this.jdbc = jdbc;
        this.premium = premium;
        this.clock = clock;
    }

    /**
     * @param activeUntil  when the running boost ends, or null
     * @param availableAt  when the next boost can start, or null if it can start now
     */
    public record BoostStatus(boolean entitled, Instant activeUntil, Instant availableAt) {
    }

    @Transactional(readOnly = true)
    public BoostStatus status(UUID userId) {
        Instant now = clock.instant();
        boolean entitled = premium.has(userId, PremiumService.Entitlement.BOOST);
        return jdbc.query("SELECT boost_until, last_boosted_at FROM user_profiles WHERE user_id = :u",
                new MapSqlParameterSource("u", userId), rs -> {
                    if (!rs.next()) {
                        return new BoostStatus(entitled, null, null);
                    }
                    Instant until = instant(rs.getTimestamp(1));
                    Instant last = instant(rs.getTimestamp(2));
                    Instant activeUntil = until != null && until.isAfter(now) ? until : null;
                    Instant next = last == null ? null : last.plus(COOLDOWN);
                    return new BoostStatus(entitled, activeUntil, next != null && next.isAfter(now) ? next : null);
                });
    }

    @Transactional
    public BoostStatus boost(UUID userId) {
        if (!premium.has(userId, PremiumService.Entitlement.BOOST)) {
            throw new ApiException(ErrorCode.PREMIUM_REQUIRED);
        }
        Instant now = clock.instant();
        // One statement: the cooldown check and the write can't race with a second tap.
        int updated = jdbc.update("""
                UPDATE user_profiles SET boost_until = :until, last_boosted_at = :now
                 WHERE user_id = :u AND profile_completed_at IS NOT NULL
                   AND (last_boosted_at IS NULL OR last_boosted_at <= :cutoff)""",
                new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now))
                        .addValue("until", Timestamp.from(now.plus(LENGTH)))
                        .addValue("cutoff", Timestamp.from(now.minus(COOLDOWN))));
        if (updated == 0) {
            throw new ApiException(ErrorCode.BOOST_UNAVAILABLE);
        }
        return status(userId);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
