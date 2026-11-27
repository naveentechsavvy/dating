package com.datingapp.database;

import com.datingapp.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the Flyway migrations apply cleanly on PostGIS and that key integrity rules
 * are enforced by the database itself (not only by application code).
 * Each test runs in a transaction that is rolled back.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class SchemaMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void allMigrationsApplySuccessfully() {
        Integer failed = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = false", Integer.class);
        Integer applied = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = true AND version IS NOT NULL", Integer.class);
        assertThat(failed).isZero();
        assertThat(applied).isGreaterThanOrEqualTo(2);
    }

    @Test
    void postgisIsAvailableAndDistanceQueriesWork() {
        assertThat(jdbc.queryForObject("SELECT postgis_version()", String.class)).isNotBlank();

        // Two points roughly 5.5 km apart.
        Boolean within10Km = jdbc.queryForObject("""
                SELECT ST_DWithin(ST_MakePoint(80.2707, 13.0827)::geography,
                                  ST_MakePoint(80.2207, 13.0627)::geography, 10000)""", Boolean.class);
        Boolean within1Km = jdbc.queryForObject("""
                SELECT ST_DWithin(ST_MakePoint(80.2707, 13.0827)::geography,
                                  ST_MakePoint(80.2207, 13.0627)::geography, 1000)""", Boolean.class);
        assertThat(within10Km).isTrue();
        assertThat(within1Km).isFalse();
    }

    @Test
    void userRequiresEmailOrPhone() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO users (password_hash) VALUES ('hash')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_users_identifier");
    }

    @Test
    void duplicateEmailIsRejected() {
        insertUserWithEmail("dup@example.com");
        assertThatThrownBy(() -> insertUserWithEmail("dup@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_users_email");
    }

    @Test
    void underageProfileIsRejected() {
        UUID user = insertUserWithEmail("young@example.com");
        LocalDate seventeen = LocalDate.now().minusYears(17);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO user_profiles (user_id, display_name, birth_date, gender)
                VALUES (?, 'Test', ?, 'WOMAN')""", user, seventeen))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_profiles_adult");
    }

    @Test
    void duplicateSwipeIsRejected() {
        UUID a = insertUserWithEmail("a@example.com");
        UUID b = insertUserWithEmail("b@example.com");
        jdbc.update("INSERT INTO swipes (swiper_id, target_id, action) VALUES (?, ?, 'LIKE')", a, b);
        assertThatThrownBy(() ->
                jdbc.update("INSERT INTO swipes (swiper_id, target_id, action) VALUES (?, ?, 'LIKE')", a, b))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_swipes_pair");
    }

    @Test
    void selfSwipeIsRejected() {
        UUID a = insertUserWithEmail("self@example.com");
        assertThatThrownBy(() ->
                jdbc.update("INSERT INTO swipes (swiper_id, target_id, action) VALUES (?, ?, 'LIKE')", a, a))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_swipes_not_self");
    }

    @Test
    void matchPairMustBeStoredInCanonicalOrder() {
        UUID a = insertUserWithEmail("m1@example.com");
        UUID b = insertUserWithEmail("m2@example.com");
        // Java's UUID.compareTo differs from PostgreSQL's uuid ordering, so ask the database.
        UUID dbLow = jdbc.queryForObject("SELECT LEAST(?::uuid, ?::uuid)", UUID.class, a, b);
        UUID dbHigh = jdbc.queryForObject("SELECT GREATEST(?::uuid, ?::uuid)", UUID.class, a, b);

        jdbc.update("INSERT INTO matches (user_low_id, user_high_id) VALUES (?, ?)", dbLow, dbHigh);
        // The reversed pair must be rejected (would otherwise create a duplicate match).

        assertThatThrownBy(() ->
                jdbc.update("INSERT INTO matches (user_low_id, user_high_id) VALUES (?, ?)", dbHigh, dbLow))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_matches_order");
    }

    private UUID insertUserWithEmail(String email) {
        return jdbc.queryForObject(
                "INSERT INTO users (email, password_hash) VALUES (?, 'hash') RETURNING id", UUID.class, email);
    }
}
