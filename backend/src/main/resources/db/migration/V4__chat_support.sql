-- Phase 5: chat support.

-- Unread counts per conversation.
CREATE INDEX ix_messages_unread ON messages (match_id, sender_id) WHERE read_at IS NULL;

-- Starter icebreakers. Admins manage these from the admin panel (Phase 7).
INSERT INTO icebreaker_questions (text, category) VALUES
    ('What''s the best trip you''ve ever taken?', 'Travel'),
    ('If you could live anywhere for a year, where would it be?', 'Travel'),
    ('What''s a dish you could eat every week?', 'Food'),
    ('Coffee, tea, or something else entirely?', 'Food'),
    ('What''s the last song you had on repeat?', 'Music'),
    ('Which concert would you go back in time to see?', 'Music'),
    ('What''s a book or show you always recommend?', 'Culture'),
    ('What does your perfect Sunday look like?', 'Lifestyle'),
    ('Are you a morning person or a night owl?', 'Lifestyle'),
    ('What''s something you''re learning right now?', 'Growth'),
    ('What''s a small thing that always makes your day better?', 'Lifestyle'),
    ('What''s the most spontaneous thing you''ve done?', 'Fun'),
    ('Which skill would you love to master instantly?', 'Fun'),
    ('What''s your go-to karaoke song?', 'Fun'),
    ('Mountains or beaches, and why?', 'Travel'),
    ('What are you most looking forward to this year?', 'Growth'),
    ('What''s a hobby you picked up recently?', 'Lifestyle'),
    ('What''s your favourite way to spend a rainy day?', 'Lifestyle'),
    ('Who in your life makes you laugh the most?', 'People'),
    ('What''s something people are often surprised to learn about you?', 'People');
