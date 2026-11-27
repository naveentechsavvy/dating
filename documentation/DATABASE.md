# Database

PostgreSQL 17 with PostGIS 3.5. The schema is managed by Flyway migrations in
[backend/src/main/resources/db/migration](../backend/src/main/resources/db/migration).

| Migration | Contents |
|---|---|
| `V1__enable_extensions.sql` | Enables `postgis` |
| `V2__core_schema.sql` | 27 tables: accounts, auth, profiles, matching, chat, safety, notifications, premium, admin and audit |
| `V3__seed_interests.sql` | Initial interest catalog: 55 interests in 9 categories |
| `V4__chat_support.sql` | Unread-message index and 20 starter icebreaker questions |
| `V5__premium_plans.sql` | Two Premium plans (INR) and an index for the free daily like limit |
| `V6__lower_premium_prices.sql` | Launch prices: 1 month ₹100, 3 months ₹260. Only plans still at the V5 price are changed. |
| `V7__engagement_features.sql` | Profile prompts (16 starters) and answers; Super Likes and like comments on `swipes`; photo and like-comment messages; hurtful-message flag; "show activity" and boost cooldown; hidden contacts (keyed phone hashes only); "Marriage" goal; Undo and Boost added to Premium plans |
| `V8__message_reactions.sql` | `message_reactions`: one emoji per person per message, removed with the message |

**Rule:** never edit a migration that has already been applied. Add a new `V<n>__description.sql` instead.

## Conventions

- Primary keys are UUIDs (`gen_random_uuid()`). The exceptions are `interests` and `audit_logs`, which use identity bigints.
- Enumerations are stored as `VARCHAR` with a `CHECK` constraint.
- All timestamps are `TIMESTAMPTZ` in UTC.
- Passwords and OTP codes are stored as BCrypt hashes. Refresh tokens are stored as SHA-256 hashes.

## Integrity rules enforced by the database

| Rule | Constraint |
|---|---|
| An account has an email or a phone number (unless deleted) | `ck_users_identifier` |
| No duplicate email or phone accounts | `uq_users_email`, `uq_users_phone` |
| Profiles belong to adults only (18+) | `ck_profiles_adult` |
| One swipe per user pair (no repeated likes or passes) | `uq_swipes_pair` |
| Users can't swipe on themselves | `ck_swipes_not_self` |
| One match per pair, stored in canonical order | `uq_matches_pair`, `ck_matches_order` |
| One pending verification request per user | `uq_verification_one_pending` |
| One active subscription per user | `uq_subscriptions_one_active` |
| Payment events are processed once | `uq_payment_provider_txn` |
| Chat messages are idempotent | `uq_messages_client_id` |

The backend tests verify these rules in `SchemaMigrationIntegrationTest`.

## Relationships

```
users 1─1 user_profiles, user_preferences
users 1─N user_photos, otp_challenges, refresh_tokens, device_tokens, consents,
          verification_requests, notifications, premium_subscriptions
users N─M interests (user_interests), profile_prompts (user_prompt_answers, up to 3)
users 1─N hidden_contacts      (keyed hashes of phone numbers, never the numbers)
users ─ swipes ─ users            (a "like" is a swipe with action = 'LIKE'; may be a Super Like and carry a comment)
users ─ matches ─ users  1─N messages 1─1 message_attachments
                           messages 1─N message_reactions (one per person)
users ─ blocks ─ users
reports → users, messages; moderation_actions → reports, users, admin_users
daily_recommendations (user, candidate, date)
premium_plans 1─N premium_subscriptions 1─N payment_transactions
admin_users → verification_requests, reports, icebreaker_questions, date_suggestions
audit_logs (append-only: actor, action, entity)
```

## Connecting locally

```bash
cd infrastructure
docker exec -it dating-postgres psql -U "$(grep ^POSTGRES_USER .env | cut -d= -f2)" -d "$(grep ^POSTGRES_DB .env | cut -d= -f2)"
```
