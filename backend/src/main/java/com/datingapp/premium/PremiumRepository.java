package com.datingapp.premium;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code premium_plans}, {@code premium_subscriptions} and {@code payment_transactions}. */
@Repository
class PremiumRepository {

    private static final String PLAN_COLUMNS = """
            p.id, p.code, p.name, p.description, p.price_minor, p.currency, p.duration_days,
            p.entitlements::text AS entitlements, p.active, p.sort_order""";

    private final NamedParameterJdbcTemplate jdbc;

    PremiumRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record PlanRow(UUID id, String code, String name, String description, long priceMinor, String currency,
                   int durationDays, String entitlementsJson, boolean active, int sortOrder) {
    }

    record SubscriptionRow(UUID id, UUID userId, UUID planId, String status, Instant startsAt, Instant endsAt,
                           String providerRef) {
    }

    List<PlanRow> plans(boolean activeOnly) {
        return jdbc.query("SELECT " + PLAN_COLUMNS + " FROM premium_plans p"
                        + (activeOnly ? " WHERE p.active" : "") + " ORDER BY p.sort_order, p.price_minor",
                new MapSqlParameterSource(), PLAN);
    }

    Optional<PlanRow> plan(UUID id) {
        return jdbc.query("SELECT " + PLAN_COLUMNS + " FROM premium_plans p WHERE p.id = :id",
                new MapSqlParameterSource("id", id), PLAN).stream().findFirst();
    }

    /** The user's subscription that is ACTIVE and not yet past its end date, with its plan. */
    Optional<PlanRow> activePlan(UUID userId, Instant now) {
        return jdbc.query("SELECT " + PLAN_COLUMNS + " " + """
                 FROM premium_subscriptions s JOIN premium_plans p ON p.id = s.plan_id
                WHERE s.user_id = :u AND s.status = 'ACTIVE' AND s.ends_at > :now""",
                new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now)), PLAN).stream().findFirst();
    }

    Optional<Instant> activeEndsAt(UUID userId, Instant now) {
        return jdbc.queryForList("""
                SELECT ends_at FROM premium_subscriptions
                 WHERE user_id = :u AND status = 'ACTIVE' AND ends_at > :now""",
                new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now)), Timestamp.class)
                .stream().findFirst().map(Timestamp::toInstant);
    }

    /** Marks ACTIVE subscriptions whose period ended as EXPIRED (keeps the one-active-per-user index usable). */
    void expireEnded(UUID userId, Instant now) {
        jdbc.update("""
                UPDATE premium_subscriptions SET status = 'EXPIRED', updated_at = :now
                 WHERE user_id = :u AND status = 'ACTIVE' AND ends_at <= :now""",
                new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now)));
    }

    void insertPending(UUID id, UUID userId, UUID planId, String provider, String providerRef, Instant now) {
        jdbc.update("""
                INSERT INTO premium_subscriptions (id, user_id, plan_id, status, provider, provider_subscription_ref,
                                                   created_at, updated_at)
                VALUES (:id, :u, :plan, 'PENDING_PAYMENT', :provider, :ref, :now, :now)""",
                new MapSqlParameterSource("id", id).addValue("u", userId).addValue("plan", planId)
                        .addValue("provider", provider).addValue("ref", providerRef)
                        .addValue("now", Timestamp.from(now)));
    }

    /** Locks the subscription for the provider's order, so duplicate webhooks are applied once. */
    Optional<SubscriptionRow> lockByProviderRef(String provider, String ref) {
        return jdbc.query("""
                SELECT id, user_id, plan_id, status, starts_at, ends_at, provider_subscription_ref
                  FROM premium_subscriptions WHERE provider = :provider AND provider_subscription_ref = :ref
                   FOR UPDATE""",
                new MapSqlParameterSource("provider", provider).addValue("ref", ref),
                (rs, i) -> new SubscriptionRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getString(4), instant(rs.getTimestamp(5)),
                        instant(rs.getTimestamp(6)), rs.getString(7))).stream().findFirst();
    }

    void activate(UUID subscriptionId, Instant startsAt, Instant endsAt) {
        jdbc.update("""
                UPDATE premium_subscriptions SET status = 'ACTIVE', starts_at = :start, ends_at = :end, updated_at = :start
                 WHERE id = :id""",
                new MapSqlParameterSource("id", subscriptionId).addValue("start", Timestamp.from(startsAt))
                        .addValue("end", Timestamp.from(endsAt)));
    }

    void markFailed(UUID subscriptionId, Instant now) {
        jdbc.update("""
                UPDATE premium_subscriptions SET status = 'PAYMENT_FAILED', updated_at = :now
                 WHERE id = :id AND status = 'PENDING_PAYMENT'""",
                new MapSqlParameterSource("id", subscriptionId).addValue("now", Timestamp.from(now)));
    }

    /** Records a provider transaction once. Returns false if this transaction id was already recorded. */
    boolean recordTransaction(UUID subscriptionId, UUID userId, String provider, String txnId, String status,
                              long amountMinor, String currency, Instant now) {
        return jdbc.update("""
                INSERT INTO payment_transactions (subscription_id, user_id, provider, provider_txn_id, status,
                                                  amount_minor, currency, created_at, updated_at)
                VALUES (:sub, :u, :provider, :txn, :status, :amount, :currency, :now, :now)
                ON CONFLICT (provider, provider_txn_id) DO NOTHING""",
                new MapSqlParameterSource("sub", subscriptionId).addValue("u", userId).addValue("provider", provider)
                        .addValue("txn", txnId).addValue("status", status).addValue("amount", amountMinor)
                        .addValue("currency", currency).addValue("now", Timestamp.from(now))) == 1;
    }

    // --- admin plan management (Phase 7) ---

    UUID insertPlan(String code, String name, String description, long priceMinor, String currency, int durationDays,
                    String entitlementsJson, boolean active, int sortOrder) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO premium_plans (id, code, name, description, price_minor, currency, duration_days,
                                           entitlements, active, sort_order)
                VALUES (:id, :code, :name, :description, :price, :currency, :days, CAST(:ent AS jsonb), :active, :sort)""",
                planParams(id, code, name, description, priceMinor, currency, durationDays, entitlementsJson, active,
                        sortOrder));
        return id;
    }

    boolean updatePlan(UUID id, String code, String name, String description, long priceMinor, String currency,
                       int durationDays, String entitlementsJson, boolean active, int sortOrder) {
        return jdbc.update("""
                UPDATE premium_plans SET code = :code, name = :name, description = :description, price_minor = :price,
                       currency = :currency, duration_days = :days, entitlements = CAST(:ent AS jsonb),
                       active = :active, sort_order = :sort, updated_at = now()
                 WHERE id = :id""",
                planParams(id, code, name, description, priceMinor, currency, durationDays, entitlementsJson, active,
                        sortOrder)) == 1;
    }

    int countActiveSubscriptions(Instant now) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM premium_subscriptions WHERE status = 'ACTIVE' AND ends_at > :now""",
                new MapSqlParameterSource("now", Timestamp.from(now)), Integer.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource planParams(UUID id, String code, String name, String description,
                                                    long priceMinor, String currency, int durationDays,
                                                    String entitlementsJson, boolean active, int sortOrder) {
        return new MapSqlParameterSource("id", id).addValue("code", code).addValue("name", name)
                .addValue("description", description).addValue("price", priceMinor).addValue("currency", currency)
                .addValue("days", durationDays).addValue("ent", entitlementsJson).addValue("active", active)
                .addValue("sort", sortOrder);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static final RowMapper<PlanRow> PLAN = (rs, i) -> new PlanRow(rs.getObject("id", UUID.class),
            rs.getString("code"), rs.getString("name"), rs.getString("description"), rs.getLong("price_minor"),
            rs.getString("currency"), rs.getInt("duration_days"), rs.getString("entitlements"),
            rs.getBoolean("active"), rs.getInt("sort_order"));
}
