-- Phase 6: initial Premium plans (prices in paise). Admins edit plans in the admin panel (Phase 7).
-- Entitlements: unlimitedLikes (no daily like limit), seeWhoLikesYou (full "Likes you" list).
INSERT INTO premium_plans (code, name, description, price_minor, currency, duration_days, entitlements, sort_order) VALUES
    ('PREMIUM_1M', 'Premium · 1 month', 'Unlimited likes and see everyone who likes you.', 49900, 'INR', 30,
     '{"unlimitedLikes": true, "seeWhoLikesYou": true}', 1),
    ('PREMIUM_3M', 'Premium · 3 months', 'Unlimited likes and see everyone who likes you. Save 20%.', 119900, 'INR', 90,
     '{"unlimitedLikes": true, "seeWhoLikesYou": true}', 2);

-- Daily like counting for the free like limit.
CREATE INDEX ix_swipes_swiper_likes ON swipes (swiper_id, created_at) WHERE action = 'LIKE';
