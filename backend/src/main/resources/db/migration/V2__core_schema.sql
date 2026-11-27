-- =====================================================================================
-- Core schema for the dating application.
-- Conventions:
--   * UUID primary keys (gen_random_uuid(), built into PostgreSQL 13+).
--   * Enumerations are VARCHAR + CHECK constraints (simpler to evolve than PG enums).
--   * All timestamps are TIMESTAMPTZ (stored in UTC).
--   * Secrets (passwords, OTP codes, refresh tokens) are only ever stored as hashes.
--   * Locations are stored at reduced precision (rounded by the application, ~1 km);
--     exact coordinates are never exposed to other users.
-- =====================================================================================

-- -------------------------------------------------------------------------------------
-- Administration (created first because several tables reference admins)
-- -------------------------------------------------------------------------------------
CREATE TABLE admin_users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(254) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    display_name    VARCHAR(100) NOT NULL,
    role            VARCHAR(20)  NOT NULL CHECK (role IN ('SUPER_ADMIN', 'MODERATOR', 'SUPPORT')),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    last_login_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_admin_users_email UNIQUE (email),
    CONSTRAINT ck_admin_users_email_lower CHECK (email = lower(email))
);

-- -------------------------------------------------------------------------------------
-- Accounts and authentication
-- -------------------------------------------------------------------------------------
CREATE TABLE users (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email               VARCHAR(254),
    phone_e164          VARCHAR(16),
    password_hash       VARCHAR(100) NOT NULL,
    email_verified_at   TIMESTAMPTZ,
    phone_verified_at   TIMESTAMPTZ,
    status              VARCHAR(30)  NOT NULL DEFAULT 'PENDING_VERIFICATION'
                        CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DEACTIVATED', 'SUSPENDED', 'BANNED', 'DELETED')),
    last_login_at       TIMESTAMPTZ,
    deactivated_at      TIMESTAMPTZ,
    deleted_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             BIGINT       NOT NULL DEFAULT 0,
    -- Unique identifiers prevent duplicate accounts. On deletion these are nulled (anonymised),
    -- except for DELETED rows, which may have neither.
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT uq_users_phone UNIQUE (phone_e164),
    CONSTRAINT ck_users_identifier CHECK (email IS NOT NULL OR phone_e164 IS NOT NULL OR status = 'DELETED'),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_users_phone_format CHECK (phone_e164 ~ '^\+[1-9][0-9]{6,14}$')
);
CREATE INDEX ix_users_status ON users (status);

CREATE TABLE otp_challenges (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID REFERENCES users (id) ON DELETE CASCADE,
    channel         VARCHAR(10)  NOT NULL CHECK (channel IN ('EMAIL', 'SMS')),
    destination     VARCHAR(254) NOT NULL,
    purpose         VARCHAR(30)  NOT NULL
                    CHECK (purpose IN ('REGISTRATION', 'LOGIN', 'PASSWORD_RESET', 'ACCOUNT_DELETION', 'CONTACT_CHANGE')),
    code_hash       VARCHAR(100) NOT NULL,
    attempts        SMALLINT     NOT NULL DEFAULT 0,
    max_attempts    SMALLINT     NOT NULL DEFAULT 5,
    expires_at      TIMESTAMPTZ  NOT NULL,
    consumed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_otp_attempts CHECK (attempts >= 0 AND attempts <= max_attempts)
);
CREATE INDEX ix_otp_destination_purpose ON otp_challenges (destination, purpose, created_at DESC);

CREATE TABLE refresh_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash      CHAR(64)     NOT NULL,           -- SHA-256 hex of the opaque token
    family_id       UUID         NOT NULL,           -- rotation family, used for reuse detection
    expires_at      TIMESTAMPTZ  NOT NULL,
    revoked_at      TIMESTAMPTZ,
    replaced_by_id  UUID REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    device_info     VARCHAR(255),
    created_ip      VARCHAR(45),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);

CREATE TABLE device_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token           VARCHAR(512) NOT NULL,
    platform        VARCHAR(10)  NOT NULL CHECK (platform IN ('ANDROID', 'IOS', 'WEB')),
    last_seen_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_device_tokens_token UNIQUE (token)
);
CREATE INDEX ix_device_tokens_user ON device_tokens (user_id);

CREATE TABLE consents (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    consent_type    VARCHAR(30)  NOT NULL CHECK (consent_type IN ('TERMS', 'PRIVACY_POLICY', 'LOCATION', 'MARKETING')),
    policy_version  VARCHAR(20)  NOT NULL,
    granted_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    withdrawn_at    TIMESTAMPTZ
);
CREATE INDEX ix_consents_user ON consents (user_id, consent_type);

-- -------------------------------------------------------------------------------------
-- Profiles
-- -------------------------------------------------------------------------------------
CREATE TABLE user_profiles (
    user_id                 UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    display_name            VARCHAR(50)  NOT NULL,
    birth_date              DATE         NOT NULL,
    gender                  VARCHAR(20)  NOT NULL CHECK (gender IN ('WOMAN', 'MAN', 'NON_BINARY', 'OTHER')),
    bio                     VARCHAR(500),
    education               VARCHAR(120),
    profession              VARCHAR(120),
    relationship_goal       VARCHAR(30)
                            CHECK (relationship_goal IN ('LONG_TERM', 'LONG_TERM_OPEN_TO_SHORT', 'SHORT_TERM_OPEN_TO_LONG',
                                                         'SHORT_TERM', 'FRIENDSHIP', 'UNSURE')),
    location                GEOGRAPHY(POINT, 4326),
    location_updated_at     TIMESTAMPTZ,
    city                    VARCHAR(100),
    visibility              VARCHAR(20)  NOT NULL DEFAULT 'PUBLIC' CHECK (visibility IN ('PUBLIC', 'MATCHES_ONLY', 'HIDDEN')),
    show_age                BOOLEAN      NOT NULL DEFAULT TRUE,
    show_distance           BOOLEAN      NOT NULL DEFAULT TRUE,
    is_verified             BOOLEAN      NOT NULL DEFAULT FALSE,
    verified_at             TIMESTAMPTZ,
    boost_until             TIMESTAMPTZ,
    profile_completed_at    TIMESTAMPTZ,
    last_active_at          TIMESTAMPTZ,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                 BIGINT       NOT NULL DEFAULT 0,
    -- Adults only. Uses current_date, so it is checked when a row is written; a row that
    -- passes stays valid forever (people only get older), so dumps/restores remain safe.
    CONSTRAINT ck_profiles_adult CHECK (birth_date <= (current_date - INTERVAL '18 years')),
    CONSTRAINT ck_profiles_birth_date_min CHECK (birth_date >= DATE '1900-01-01')
);
CREATE INDEX ix_profiles_location ON user_profiles USING GIST (location);
CREATE INDEX ix_profiles_discovery ON user_profiles (visibility, gender, birth_date);
CREATE INDEX ix_profiles_last_active ON user_profiles (last_active_at DESC);

CREATE TABLE user_preferences (
    user_id             UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    min_age             SMALLINT      NOT NULL DEFAULT 18,
    max_age             SMALLINT      NOT NULL DEFAULT 99,
    max_distance_km     INTEGER       NOT NULL DEFAULT 50,
    interested_in       VARCHAR(20)[] NOT NULL DEFAULT '{}',
    relationship_goals  VARCHAR(30)[] NOT NULL DEFAULT '{}',
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_preferences_age CHECK (min_age >= 18 AND max_age <= 120 AND min_age <= max_age),
    CONSTRAINT ck_preferences_distance CHECK (max_distance_km BETWEEN 1 AND 500)
);

CREATE TABLE interests (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50)  NOT NULL,
    category    VARCHAR(50)  NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_interests_name_ci ON interests (lower(name));

CREATE TABLE user_interests (
    user_id     UUID   NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    interest_id BIGINT NOT NULL REFERENCES interests (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, interest_id)
);
CREATE INDEX ix_user_interests_interest ON user_interests (interest_id);

CREATE TABLE user_photos (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    object_key          VARCHAR(255) NOT NULL,
    content_type        VARCHAR(50)  NOT NULL,
    size_bytes          BIGINT       NOT NULL CHECK (size_bytes > 0),
    width               INTEGER,
    height              INTEGER,
    position            SMALLINT     NOT NULL CHECK (position BETWEEN 0 AND 5),
    is_primary          BOOLEAN      NOT NULL DEFAULT FALSE,
    privacy             VARCHAR(20)  NOT NULL DEFAULT 'PUBLIC' CHECK (privacy IN ('PUBLIC', 'MATCHES_ONLY')),
    moderation_status   VARCHAR(20)  NOT NULL DEFAULT 'PENDING' CHECK (moderation_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_photos_object_key UNIQUE (object_key),
    -- Deferred so photos can be reordered within one transaction.
    CONSTRAINT uq_user_photos_position UNIQUE (user_id, position) DEFERRABLE INITIALLY DEFERRED
);
CREATE UNIQUE INDEX uq_user_photos_one_primary ON user_photos (user_id) WHERE is_primary;

-- -------------------------------------------------------------------------------------
-- Verification
-- -------------------------------------------------------------------------------------
CREATE TABLE verification_requests (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    selfie_object_key   VARCHAR(255) NOT NULL,
    status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    -- Populated only when a real liveness-detection provider is integrated.
    liveness_provider   VARCHAR(50),
    liveness_result     VARCHAR(30),
    rejection_reason    VARCHAR(500),
    reviewed_by         UUID REFERENCES admin_users (id) ON DELETE SET NULL,
    reviewed_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_verification_one_pending ON verification_requests (user_id) WHERE status = 'PENDING';
CREATE INDEX ix_verification_status ON verification_requests (status, created_at);

-- -------------------------------------------------------------------------------------
-- Matching. A "like" is a swipe with action = 'LIKE' (single source of truth).
-- -------------------------------------------------------------------------------------
CREATE TABLE swipes (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    swiper_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    action      VARCHAR(10) NOT NULL CHECK (action IN ('LIKE', 'PASS')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_swipes_pair UNIQUE (swiper_id, target_id),
    CONSTRAINT ck_swipes_not_self CHECK (swiper_id <> target_id)
);
CREATE INDEX ix_swipes_received_likes ON swipes (target_id, created_at DESC) WHERE action = 'LIKE';

CREATE TABLE matches (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- The pair is stored in a canonical order so (A,B) and (B,A) cannot both exist.
    user_low_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    user_high_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'UNMATCHED')),
    unmatched_by    UUID REFERENCES users (id) ON DELETE SET NULL,
    unmatched_at    TIMESTAMPTZ,
    last_message_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_matches_pair UNIQUE (user_low_id, user_high_id),
    CONSTRAINT ck_matches_order CHECK (user_low_id < user_high_id)
);
CREATE INDEX ix_matches_high ON matches (user_high_id);

CREATE TABLE daily_recommendations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    candidate_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    for_date        DATE         NOT NULL,
    rank            SMALLINT     NOT NULL,
    score           NUMERIC(5, 2) NOT NULL,
    reasons         JSONB        NOT NULL DEFAULT '[]'::jsonb,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SEEN', 'LIKED', 'PASSED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_daily_reco UNIQUE (user_id, candidate_id, for_date),
    CONSTRAINT ck_daily_reco_not_self CHECK (user_id <> candidate_id)
);
CREATE INDEX ix_daily_reco_user_date ON daily_recommendations (user_id, for_date, rank);

-- -------------------------------------------------------------------------------------
-- Chat
-- -------------------------------------------------------------------------------------
CREATE TABLE icebreaker_questions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    text        VARCHAR(300) NOT NULL,
    category    VARCHAR(50),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by  UUID REFERENCES admin_users (id) ON DELETE SET NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE messages (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    match_id            UUID          NOT NULL REFERENCES matches (id) ON DELETE CASCADE,
    sender_id           UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type                VARCHAR(20)   NOT NULL CHECK (type IN ('TEXT', 'VOICE', 'ICEBREAKER')),
    body                VARCHAR(2000),
    icebreaker_id       UUID REFERENCES icebreaker_questions (id) ON DELETE SET NULL,
    client_message_id   UUID,                -- idempotency key supplied by the client
    delivered_at        TIMESTAMPTZ,
    read_at             TIMESTAMPTZ,
    deleted_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_messages_client_id UNIQUE (sender_id, client_message_id),
    CONSTRAINT ck_messages_body CHECK (type = 'VOICE' OR body IS NOT NULL)
);
CREATE INDEX ix_messages_match_created ON messages (match_id, created_at DESC);

CREATE TABLE message_attachments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_id      UUID         NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    object_key      VARCHAR(255) NOT NULL,
    content_type    VARCHAR(50)  NOT NULL,
    size_bytes      BIGINT       NOT NULL CHECK (size_bytes > 0),
    duration_ms     INTEGER CHECK (duration_ms > 0),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_attachments_message UNIQUE (message_id),
    CONSTRAINT uq_attachments_object_key UNIQUE (object_key)
);

-- -------------------------------------------------------------------------------------
-- Safety and moderation
-- -------------------------------------------------------------------------------------
CREATE TABLE blocks (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    blocker_id  UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id  UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_blocks_pair UNIQUE (blocker_id, blocked_id),
    CONSTRAINT ck_blocks_not_self CHECK (blocker_id <> blocked_id)
);
CREATE INDEX ix_blocks_blocked ON blocks (blocked_id);

CREATE TABLE reports (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- SET NULL keeps moderation history even if an account is later deleted.
    reporter_id         UUID REFERENCES users (id) ON DELETE SET NULL,
    reported_user_id    UUID REFERENCES users (id) ON DELETE SET NULL,
    message_id          UUID REFERENCES messages (id) ON DELETE SET NULL,
    reason              VARCHAR(30)   NOT NULL
                        CHECK (reason IN ('FAKE_PROFILE', 'HARASSMENT', 'INAPPROPRIATE_CONTENT', 'SPAM_OR_SCAM',
                                          'UNDERAGE', 'HATE_SPEECH', 'OTHER')),
    details             VARCHAR(1000),
    evidence_snapshot   JSONB,           -- copy of reported content at report time
    status              VARCHAR(20)   NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_REVIEW', 'RESOLVED', 'DISMISSED')),
    assigned_admin_id   UUID REFERENCES admin_users (id) ON DELETE SET NULL,
    resolved_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_reports_status ON reports (status, created_at);
CREATE INDEX ix_reports_reported_user ON reports (reported_user_id);

CREATE TABLE moderation_actions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    report_id       UUID REFERENCES reports (id) ON DELETE SET NULL,
    target_user_id  UUID REFERENCES users (id) ON DELETE SET NULL,
    admin_id        UUID REFERENCES admin_users (id) ON DELETE SET NULL,
    action          VARCHAR(30)   NOT NULL
                    CHECK (action IN ('WARN', 'SUSPEND', 'BAN', 'REINSTATE', 'DISMISS_REPORT', 'REMOVE_PHOTO', 'REMOVE_CONTENT')),
    note            VARCHAR(1000),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_moderation_target ON moderation_actions (target_user_id, created_at DESC);

-- -------------------------------------------------------------------------------------
-- Notifications
-- -------------------------------------------------------------------------------------
CREATE TABLE notifications (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        VARCHAR(30)  NOT NULL
                CHECK (type IN ('NEW_LIKE', 'NEW_MATCH', 'NEW_MESSAGE', 'VERIFICATION_UPDATE', 'ACCOUNT_UPDATE', 'SUBSCRIPTION_UPDATE')),
    title       VARCHAR(150) NOT NULL,
    body        VARCHAR(500),
    payload     JSONB,
    read_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;

-- -------------------------------------------------------------------------------------
-- Premium. Subscriptions become ACTIVE only after a verified payment-provider event.
-- -------------------------------------------------------------------------------------
CREATE TABLE premium_plans (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code            VARCHAR(50)  NOT NULL,
    name            VARCHAR(100) NOT NULL,
    description     VARCHAR(500),
    price_minor     BIGINT       NOT NULL CHECK (price_minor >= 0),   -- smallest currency unit
    currency        CHAR(3)      NOT NULL,
    duration_days   INTEGER      NOT NULL CHECK (duration_days > 0),
    entitlements    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order      INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_premium_plans_code UNIQUE (code)
);

CREATE TABLE premium_subscriptions (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    plan_id                     UUID        NOT NULL REFERENCES premium_plans (id) ON DELETE RESTRICT,
    status                      VARCHAR(20) NOT NULL
                                CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'CANCELLED', 'EXPIRED', 'PAYMENT_FAILED')),
    starts_at                   TIMESTAMPTZ,
    ends_at                     TIMESTAMPTZ,
    cancelled_at                TIMESTAMPTZ,
    provider                    VARCHAR(30),
    provider_subscription_ref   VARCHAR(255),
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_subscription_period CHECK (ends_at IS NULL OR starts_at IS NULL OR ends_at > starts_at)
);
CREATE UNIQUE INDEX uq_subscriptions_one_active ON premium_subscriptions (user_id) WHERE status = 'ACTIVE';

CREATE TABLE payment_transactions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subscription_id     UUID REFERENCES premium_subscriptions (id) ON DELETE SET NULL,
    user_id             UUID REFERENCES users (id) ON DELETE SET NULL,
    provider            VARCHAR(30)  NOT NULL,
    provider_txn_id     VARCHAR(255) NOT NULL,
    status              VARCHAR(20)  NOT NULL CHECK (status IN ('CREATED', 'SUCCEEDED', 'FAILED', 'REFUNDED')),
    amount_minor        BIGINT       NOT NULL CHECK (amount_minor >= 0),
    currency            CHAR(3)      NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_payment_provider_txn UNIQUE (provider, provider_txn_id)
);

-- -------------------------------------------------------------------------------------
-- Date suggestions (public venues only; never user locations)
-- -------------------------------------------------------------------------------------
CREATE TABLE date_suggestions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title           VARCHAR(150) NOT NULL,
    description     VARCHAR(1000),
    category        VARCHAR(20)  NOT NULL
                    CHECK (category IN ('COFFEE', 'FOOD', 'OUTDOORS', 'CULTURE', 'ACTIVITY', 'NIGHTLIFE', 'OTHER')),
    city            VARCHAR(100),
    venue_name      VARCHAR(150),
    location        GEOGRAPHY(POINT, 4326),
    price_level     SMALLINT CHECK (price_level BETWEEN 1 AND 4),
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by      UUID REFERENCES admin_users (id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_date_suggestions_city ON date_suggestions (city) WHERE active;
CREATE INDEX ix_date_suggestions_location ON date_suggestions USING GIST (location);

-- -------------------------------------------------------------------------------------
-- Audit log (append-only)
-- -------------------------------------------------------------------------------------
CREATE TABLE audit_logs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_type      VARCHAR(10)  NOT NULL CHECK (actor_type IN ('USER', 'ADMIN', 'SYSTEM')),
    actor_id        UUID,
    action          VARCHAR(60)  NOT NULL,
    entity_type     VARCHAR(40),
    entity_id       VARCHAR(64),
    metadata        JSONB,
    ip_address      VARCHAR(45),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_created ON audit_logs (created_at DESC);
CREATE INDEX ix_audit_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX ix_audit_actor ON audit_logs (actor_id, created_at DESC);
