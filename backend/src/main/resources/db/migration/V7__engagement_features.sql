-- Phase 9: engagement and safety features.
-- Profile prompts, super likes, likes with a comment, photos in chat, "active" status, boost, undo,
-- hide from contacts, offensive-message flags, and "marriage" as a relationship goal.

-- Drops the CHECK constraints on a table whose definition mentions a column. The V2 checks were declared
-- inline, so their generated names are not written anywhere; finding them by definition is reliable.
CREATE FUNCTION pg_temp.drop_checks(tbl regclass, col text) RETURNS void AS $$
DECLARE
    c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
              WHERE conrelid = tbl AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%' || col || '%'
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', tbl, c.conname);
    END LOOP;
END;
$$ LANGUAGE plpgsql;

-- ---------------------------------------------------------------- "Looking for": marriage
SELECT pg_temp.drop_checks('user_profiles', 'relationship_goal');
ALTER TABLE user_profiles ADD CONSTRAINT ck_profiles_relationship_goal
    CHECK (relationship_goal IN ('MARRIAGE', 'LONG_TERM', 'LONG_TERM_OPEN_TO_SHORT', 'SHORT_TERM_OPEN_TO_LONG',
                                 'SHORT_TERM', 'FRIENDSHIP', 'UNSURE'));

-- ---------------------------------------------------------------- profile prompts
CREATE TABLE profile_prompts (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    text        VARCHAR(150) NOT NULL,
    category    VARCHAR(50),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_profile_prompts_text_ci ON profile_prompts (lower(text));

CREATE TABLE user_prompt_answers (
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    prompt_id   BIGINT       NOT NULL REFERENCES profile_prompts (id) ON DELETE CASCADE,
    answer      VARCHAR(300) NOT NULL CHECK (length(btrim(answer)) > 0),
    position    SMALLINT     NOT NULL CHECK (position BETWEEN 0 AND 2),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, prompt_id),
    CONSTRAINT uq_prompt_answers_position UNIQUE (user_id, position) DEFERRABLE INITIALLY DEFERRED
);

INSERT INTO profile_prompts (text, category) VALUES
    ('My perfect Sunday is…', 'Lifestyle'),
    ('I''m looking for…', 'Dating'),
    ('A green flag I look for is…', 'Dating'),
    ('We''ll get along if…', 'Dating'),
    ('The way to win me over is…', 'Dating'),
    ('My most controversial opinion is…', 'Fun'),
    ('I geek out on…', 'Fun'),
    ('Two truths and a lie…', 'Fun'),
    ('The best trip I''ve taken was…', 'Travel'),
    ('My go-to comfort food is…', 'Food'),
    ('A shower thought I recently had…', 'Fun'),
    ('My simple pleasures are…', 'Lifestyle'),
    ('I''m weirdly attracted to…', 'Fun'),
    ('Together, we could…', 'Dating'),
    ('A life goal of mine is…', 'Growth'),
    ('I''m happiest when…', 'Lifestyle');

-- ---------------------------------------------------------------- super likes and likes with a comment
ALTER TABLE swipes
    ADD COLUMN is_super          BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN comment           VARCHAR(300),
    ADD COLUMN comment_photo_id  UUID REFERENCES user_photos (id) ON DELETE SET NULL,
    ADD COLUMN comment_prompt_id BIGINT REFERENCES profile_prompts (id) ON DELETE SET NULL,
    -- Only likes carry extras, and a comment is about one photo or one prompt at most.
    ADD CONSTRAINT ck_swipes_like_extras CHECK (action = 'LIKE'
        OR (NOT is_super AND comment IS NULL AND comment_photo_id IS NULL AND comment_prompt_id IS NULL)),
    ADD CONSTRAINT ck_swipes_comment_target CHECK (comment_photo_id IS NULL OR comment_prompt_id IS NULL);
CREATE INDEX ix_swipes_swiper_super ON swipes (swiper_id, created_at) WHERE is_super;

-- ---------------------------------------------------------------- chat: photos, like comments, flags
SELECT pg_temp.drop_checks('messages', 'type');
ALTER TABLE messages
    ADD CONSTRAINT ck_messages_type CHECK (type IN ('TEXT', 'VOICE', 'ICEBREAKER', 'IMAGE', 'LIKE_COMMENT')),
    ADD CONSTRAINT ck_messages_body CHECK (type IN ('VOICE', 'IMAGE') OR body IS NOT NULL),
    -- Sent although the app warned it may be offensive. Counted by the admin "flagged accounts" rules.
    ADD COLUMN flagged BOOLEAN NOT NULL DEFAULT FALSE,
    -- For LIKE_COMMENT messages: what the comment was about, e.g. the prompt that was liked.
    ADD COLUMN context VARCHAR(200);
CREATE INDEX ix_messages_flagged ON messages (sender_id, created_at) WHERE flagged;

ALTER TABLE message_attachments
    ADD COLUMN width  INTEGER CHECK (width > 0),
    ADD COLUMN height INTEGER CHECK (height > 0);

-- ---------------------------------------------------------------- activity status and boost
-- user_profiles.last_active_at and boost_until already exist (V2).
ALTER TABLE user_profiles
    ADD COLUMN show_activity    BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN last_boosted_at  TIMESTAMPTZ;

-- ---------------------------------------------------------------- hide from contacts
-- Phone numbers are stored only as keyed hashes (HMAC-SHA256 with a server secret), never in plain text.
ALTER TABLE users ADD COLUMN phone_hash BYTEA;
CREATE INDEX ix_users_phone_hash ON users (phone_hash) WHERE phone_hash IS NOT NULL;

CREATE TABLE hidden_contacts (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    phone_hash  BYTEA       NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, phone_hash)
);
CREATE INDEX ix_hidden_contacts_hash ON hidden_contacts (phone_hash);

-- ---------------------------------------------------------------- Premium: undo and boost
UPDATE premium_plans
   SET entitlements = entitlements || '{"undo": true, "boost": true}'::jsonb,
       updated_at = now()
 WHERE code IN ('PREMIUM_1M', 'PREMIUM_3M');
