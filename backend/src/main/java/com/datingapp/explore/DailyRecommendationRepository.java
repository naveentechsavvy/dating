package com.datingapp.explore;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The {@code daily_recommendations} table, owned by this module. */
@Repository
class DailyRecommendationRepository {

    private final NamedParameterJdbcTemplate jdbc;

    DailyRecommendationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean existsFor(UUID userId, LocalDate date) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM daily_recommendations WHERE user_id = :user AND for_date = :date)""",
                new MapSqlParameterSource("user", userId).addValue("date", date), Boolean.class));
    }

    /** Idempotent: a concurrent request that already stored the same pick is ignored. */
    void insert(UUID userId, UUID candidateId, LocalDate date, int rank, int score, String reasonsJson) {
        jdbc.update("""
                INSERT INTO daily_recommendations (user_id, candidate_id, for_date, rank, score, reasons)
                VALUES (:user, :candidate, :date, :rank, :score, CAST(:reasons AS jsonb))
                ON CONFLICT (user_id, candidate_id, for_date) DO NOTHING""",
                new MapSqlParameterSource("user", userId).addValue("candidate", candidateId)
                        .addValue("date", date).addValue("rank", rank)
                        .addValue("score", BigDecimal.valueOf(score)).addValue("reasons", reasonsJson));
    }

    /** Today's picks that haven't been answered yet, best first. */
    List<UUID> openPicks(UUID userId, LocalDate date) {
        return jdbc.queryForList("""
                SELECT candidate_id FROM daily_recommendations
                 WHERE user_id = :user AND for_date = :date AND status IN ('PENDING', 'SEEN')
                 ORDER BY rank""", new MapSqlParameterSource("user", userId).addValue("date", date), UUID.class);
    }

    /** Puts a passed pick back for that day (after an undo). */
    void reopen(UUID userId, UUID candidateId, LocalDate date) {
        jdbc.update("""
                UPDATE daily_recommendations SET status = 'SEEN'
                 WHERE user_id = :user AND candidate_id = :candidate AND for_date = :date AND status = 'PASSED'""",
                new MapSqlParameterSource("user", userId).addValue("candidate", candidateId).addValue("date", date));
    }

    void markAnswered(UUID userId, UUID candidateId, String status) {
        jdbc.update("""
                UPDATE daily_recommendations SET status = :status
                 WHERE user_id = :user AND candidate_id = :candidate AND status IN ('PENDING', 'SEEN')""",
                new MapSqlParameterSource("user", userId).addValue("candidate", candidateId)
                        .addValue("status", status));
    }
}
