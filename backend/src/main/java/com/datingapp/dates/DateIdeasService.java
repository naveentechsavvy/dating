package com.datingapp.dates;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.matching.MatchingService;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Date ideas: public venues curated by admins. Suggestions for a match are chosen by the viewer's own city
 * or location only, so they never reveal where the other person is. The SQL lives here because this module
 * owns {@code date_suggestions} and only reads the viewer's own city and location.
 */
@Service
public class DateIdeasService {

    public enum Category { COFFEE, FOOD, OUTDOORS, CULTURE, ACTIVITY, NIGHTLIFE, OTHER }

    private static final int NEARBY_METERS = 25_000;
    private static final int MAX_IDEAS = 10;

    private final NamedParameterJdbcTemplate jdbc;
    private final MatchingService matching;

    DateIdeasService(NamedParameterJdbcTemplate jdbc, MatchingService matching) {
        this.jdbc = jdbc;
        this.matching = matching;
    }

    public record DateIdea(UUID id, String title, String description, Category category, String city,
                           String venueName, Integer priceLevel, Double latitude, Double longitude, boolean active) {
    }

    /** Ideas in the viewer's city or within 25 km of them; requires an active match. */
    @Transactional(readOnly = true)
    public List<DateIdea> forMatch(UUID userId, UUID matchId) {
        if (matching.otherParticipant(matchId, userId).isEmpty()) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return jdbc.query("""
                WITH me AS (SELECT city, location FROM user_profiles WHERE user_id = :u)
                SELECT d.*, ST_Y(d.location::geometry) AS lat, ST_X(d.location::geometry) AS lon
                  FROM date_suggestions d LEFT JOIN me ON TRUE
                 WHERE d.active
                   AND ((me.city IS NOT NULL AND lower(d.city) = lower(me.city))
                        OR (me.location IS NOT NULL AND d.location IS NOT NULL
                            AND ST_DWithin(d.location, me.location, :radius)))
                 ORDER BY CASE WHEN me.location IS NULL OR d.location IS NULL THEN NULL
                               ELSE ST_Distance(d.location, me.location) END NULLS LAST, d.title
                 LIMIT :limit""",
                new MapSqlParameterSource("u", userId).addValue("radius", NEARBY_METERS).addValue("limit", MAX_IDEAS),
                ROW);
    }

    // --- admin (Phase 7) ---

    @Transactional(readOnly = true)
    public List<DateIdea> all() {
        return jdbc.query("""
                SELECT d.*, ST_Y(d.location::geometry) AS lat, ST_X(d.location::geometry) AS lon
                  FROM date_suggestions d ORDER BY d.city NULLS LAST, d.title""", new MapSqlParameterSource(), ROW);
    }

    /** Creates ({@code id} null) or updates an idea. Coordinates are optional; both or neither must be given. */
    @Transactional
    public DateIdea save(UUID id, UUID adminId, String title, String description, Category category, String city,
                         String venueName, Integer priceLevel, Double latitude, Double longitude, boolean active) {
        MapSqlParameterSource p = new MapSqlParameterSource("title", title).addValue("description", description)
                .addValue("category", category.name()).addValue("city", city).addValue("venue", venueName)
                .addValue("price", priceLevel).addValue("lat", latitude).addValue("lon", longitude)
                .addValue("active", active).addValue("admin", adminId);
        String location = "CASE WHEN CAST(:lat AS float8) IS NULL OR CAST(:lon AS float8) IS NULL THEN NULL "
                + "ELSE ST_SetSRID(ST_MakePoint(CAST(:lon AS float8), CAST(:lat AS float8)), 4326)::geography END";
        UUID ideaId = id == null ? UUID.randomUUID() : id;
        p.addValue("id", ideaId);
        int changed = id == null
                ? jdbc.update("""
                        INSERT INTO date_suggestions (id, title, description, category, city, venue_name, location,
                                                      price_level, active, created_by)
                        VALUES (:id, :title, :description, :category, :city, :venue, %s, :price, :active, :admin)"""
                        .formatted(location), p)
                : jdbc.update("""
                        UPDATE date_suggestions SET title = :title, description = :description, category = :category,
                               city = :city, venue_name = :venue, location = %s, price_level = :price,
                               active = :active, updated_at = now()
                         WHERE id = :id""".formatted(location), p);
        if (changed == 0) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return jdbc.query("""
                SELECT d.*, ST_Y(d.location::geometry) AS lat, ST_X(d.location::geometry) AS lon
                  FROM date_suggestions d WHERE d.id = :id""", new MapSqlParameterSource("id", ideaId), ROW).getFirst();
    }

    private static final RowMapper<DateIdea> ROW = (rs, i) -> {
        int price = rs.getInt("price_level");
        Integer priceLevel = rs.wasNull() ? null : price;
        double lat = rs.getDouble("lat");
        Double latitude = rs.wasNull() ? null : lat;
        double lon = rs.getDouble("lon");
        Double longitude = rs.wasNull() ? null : lon;
        return new DateIdea(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("description"),
                Category.valueOf(rs.getString("category")), rs.getString("city"), rs.getString("venue_name"),
                priceLevel, latitude, longitude, rs.getBoolean("active"));
    };
}
