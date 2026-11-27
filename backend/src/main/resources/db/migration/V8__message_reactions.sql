-- Reactions to chat messages: each person can leave one emoji on a message (changing it replaces the old one).
-- Reactions are removed with their message, which is removed with its match.
CREATE TABLE message_reactions (
    message_id  UUID        NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    emoji       VARCHAR(16) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, user_id)
);

CREATE INDEX ix_message_reactions_user ON message_reactions (user_id);
