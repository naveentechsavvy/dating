# Architecture

## Overview

```
 Flutter app ──HTTPS/JSON + STOMP/WebSocket──┐
                                             ▼
 Angular admin ──HTTPS/JSON──────▶  Spring Boot API (modular monolith)
                                     │        │         │
                              PostgreSQL   Valkey     MinIO (S3 API)
                              + PostGIS   (cache,    (photos, voice,
                              (Flyway)    rate limit) selfies; private)
```

There is one deployable backend. Domain modules live in separate packages under `com.datingapp`. Modules communicate through service interfaces or Spring application events, never through each other's repositories.

## Backend modules

| Package | Responsibility | Phase |
|---|---|---|
| `common` | Response envelope, error codes, exception handling, request ids | 2 ✅ |
| `config` | Security, CORS, OpenAPI (WebSocket, MinIO and Valkey config added when needed) | 2 ✅ |
| `system` | Public API status endpoint | 2 ✅ |
| `auth` | Registration, OTP, JWT access and refresh tokens, password reset | 3 ✅ |
| `user`, `profile`, `media` | Accounts, profiles, preferences, interests, photos, location | 3 ✅ |
| `matching`, `explore` | Swipes, matches, compatibility scoring, daily recommendations, discovery | 4 ✅ |
| `chat`, `notification` | Real-time chat, icebreakers, voice messages, FCM push | 5 ✅ |
| `verification`, `safety`, `premium`, `dates`, `account` | Selfie review, block and report, privacy, premium entitlements, date ideas, deactivate/delete/export | 6 ✅ |
| `admin` | Admin APIs, dashboard statistics, audit log, admin accounts and roles | 7 ✅ |

Each module follows `controller → service → repository`. It uses DTOs at the API boundary and keeps its entities internal to the module.

## Cross-cutting conventions

- **API responses:** every endpoint returns `{ success, data?, error?: { code, message, fieldErrors?, requestId? }, timestamp }`. Error codes are defined in `ErrorCode`, and HTTP statuses follow REST semantics.
- **Request tracing:** every response carries `X-Request-Id`. The same id appears in the server logs and in error bodies.
- **Security:** the API is stateless with no sessions or cookies. Everything requires authentication unless it is explicitly listed as public in `SecurityConfig`. Errors are never returned as raw stack traces.
- **Configuration:** secrets come only from environment variables or the git-ignored `infrastructure/.env`.
- **Database:** the schema is owned by Flyway. Hibernate runs with `ddl-auto=validate` and never changes the schema.
- **Location privacy:** only rounded coordinates are stored. Other users only ever see a distance bucket or city name.
- **Payments:** a subscription becomes active only after a verified payment-provider event. No success is ever simulated.
- **Module boundaries in practice:** `auth` reaches accounts only through `UserService`. `profile` reads photos through `PhotoService` and learns about photo changes from the `PhotosChangedEvent` that `media` publishes. `media` doesn't depend on `profile`.

## Authentication (Phase 3)

The endpoints are listed in [API.md](API.md).

- **Access tokens** are HS256 JWTs (15 minutes) with the audience `dating-app-user`. Admin tokens (Phase 7) will use a different audience, so they can't be used on user endpoints. Access tokens are stateless: a suspension takes effect when the token next refreshes, at most 15 minutes later.
- **Refresh tokens** are random 256-bit values (30 days). Only their SHA-256 hash is stored. Every refresh rotates the token. Presenting an already-rotated token revokes the whole token family, which ends that sign-in. The mobile app therefore refreshes one request at a time (`AuthInterceptor` is a queued interceptor).
- **OTP codes** are 6 digits, BCrypt-hashed, valid for 10 minutes, and allow 5 attempts. Failed attempts are committed even when the request fails. Only the newest code for a destination works, and resends have a 60-second cooldown. Email codes go out over SMTP (Mailpit locally). **SMS is a mock:** no provider is integrated, so with `OTP_SMS_MOCK_ENABLED=true` the code is written to the backend log, and with it `false` phone sign-up is refused. For local testing, `OTP_DEV_FIXED_CODE` makes every code a fixed 6-digit value. It is refused at startup unless the SMS mock is on, and a warning is logged.
- **Account enumeration:** login failures look the same for unknown accounts and wrong passwords, including the time taken. "Forgot password" for an unknown account creates a decoy challenge that is never sent and can never be verified.
- **Rate limits** (Valkey): registrations per IP, login attempts per IP, failed logins per account (10 per 15 minutes), codes sent per destination, and password resets per account and per IP.

## Photos and location (Phase 3)

- Uploads must be JPEG or PNG, up to 10 MB and at least 200 × 200 px. The type is detected from the file content. Every upload is decoded and **re-encoded to JPEG with no metadata**, so EXIF GPS data is removed. EXIF orientation is applied first, and images are scaled down to 1600 px on the long edge.
- Objects live in a private bucket. The API serves the bytes at `GET /api/v1/photos/{id}`, which checks access with `VisibilityPolicy` (see below).
- Location is rounded to 2 decimal places (about 1 km) before it's stored.

## Discovery and matching (Phase 4)

- **Write side (`matching`):** swipes, match creation and unmatching. A swipe locks the pair with a transaction-scoped PostgreSQL advisory lock, so two people liking each other at the same moment still get exactly one match. Match pairs are ordered by PostgreSQL's `LEAST`/`GREATEST` because Java and PostgreSQL order UUIDs differently. `MatchingEvents` (`SwipeRecorded`, `MatchCreated`) are published for other modules; Phase 5 notifications will listen to `MatchCreated`.
- **Who can see whom (`matching.VisibilityPolicy`):** one rule used for profile pages, swipes and photo bytes. The account must be active and the profile complete, there must be no block in either direction, and the profile must be public, or the two must have an active match, or the person must have liked the viewer.
- **Read side (`explore`):** the discover feed, daily picks, likes received, matches and profile pages. `CandidateRepository` filters in a single SQL query, using PostGIS `ST_DWithin` on the location index. The candidate pool is limited to the 200 nearest matches before scoring, ranking and assembling cards in Java (`CompatibilityScorer`, `DistanceBuckets`).
- **Shared tables, read-only:** `VisibilityPolicy` and `CandidateRepository` read tables owned by other modules (profiles, preferences, accounts, blocks). They are the documented exception to "modules don't share tables", because doing the same checks through several services would cost several queries per photo or card. Neither of them writes to those tables.
- **Daily picks** are stored in `daily_recommendations` on the first request of each UTC day, so they stay stable all day. A `SwipeRecorded` listener marks a pick as `LIKED` or `PASSED`, which removes it from the list.

## Chat and notifications (Phase 5)

- **Writes go through REST; WebSocket only pushes.** Messages are sent with `POST`, and a client-generated `clientMessageId` makes retries safe. The server then pushes `{ type, data }` events (`MESSAGE`, `READ`, `NOTIFICATION`) to `/user/queue/events` over STOMP at `/ws`. The STOMP `CONNECT` frame must carry a valid user token for an active account. Clients may only subscribe to their own queue, and they can never `SEND`.
- The broker runs in memory, which suits one backend instance. Running several instances needs a shared broker relay (for example RabbitMQ).
- **Voice messages** are M4A/AAC or Ogg, detected from the file content, up to 2 MB and 2 minutes. The duration is reported by the app, because the server doesn't decode audio.
- **Notifications** are stored rows (likes, matches, verification, account and Premium updates), sent live over the WebSocket and pushed through FCM when `FCM_SERVICE_ACCOUNT_FILE` is set. New-message pushes aren't stored, since conversations have their own unread counts. Push texts never include names or message content, because they appear on a locked screen. Notifications are sent after the triggering transaction commits.
- **Push in the app (Android):** `core/push/push_messaging.dart` wraps Firebase Messaging, and Firebase is initialised only on Android. After sign-in, the app asks for notification permission and registers its FCM registration token with `POST /me/devices`. It registers again when Firebase replaces the token. Sign-out removes the token first (`POST /me/devices/remove`), so the next person on the phone doesn't get this account's notifications. Tapping a push opens the chat for messages and matches, and the notification list for everything else. The app still uses `getToken`, which firebase_messaging 17 deprecates, because the backend's FCM v1 `message.token` is known to accept registration tokens.

## Safety, privacy, verification, accounts and Premium (Phase 6)

- **Blocks** hide both people from each other everywhere and end any match. The blocked person is never told. **Reports** copy the reported profile and message into `evidence_snapshot`, so the evidence survives later edits.
- **Privacy:** profile visibility (public, or matches only), whether to show age and distance, and per-photo "matches only".
- **Selfie verification is a manual review:** a moderator compares the selfie with the profile photos. The app never claims liveness detection.
- **Account deletion** runs in a single transaction in `account.AccountDataRepository`. That class is the one documented cross-module *write*, so an account can never be left half-deleted. Personal data and conversations are removed, and the `users` row is anonymised. Payment records and reports are kept. Stored files are deleted after the transaction commits. **Export** returns all of the person's data as JSON.
- **Premium:** a subscription becomes `ACTIVE` only when a Razorpay webhook arrives with a valid HMAC signature, for the plan's exact amount and currency. Duplicate webhooks are applied once. Free accounts get `PREMIUM_FREE_DAILY_LIKES` likes per UTC day. With `PREMIUM_LIKES_LIST_REQUIRES_PREMIUM`, free accounts see only how many people like them; the server never sends who.

## Admin (Phase 7)

- **Separate tokens:** admins sign in at `/api/v1/admin/auth/login` and get a 2-hour token with the `dating-app-admin` audience and a `role` claim. A separate security filter chain serves `/api/v1/admin/**`, so user tokens and admin tokens are each rejected on the other's APIs. Each request also checks that the admin is still active.
- **Roles:**
  - `SUPPORT` can read everything.
  - `MODERATOR` can also review selfies and reports, approve or reject photos, warn, suspend and reinstate users, and edit content.
  - `SUPER_ADMIN` can also ban users, edit plans, manage admins and read the audit log.
  - There is always at least one active super admin.
- **Audit log:** every admin change is written to `audit_logs` in the same transaction as the change. Account deletions are recorded too.
- **First admin:** created on startup from `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD`, but only while no admin exists.

## Hardening (Phase 8)

- A user's access token works only while the account is `ACTIVE`. This is checked on every request and on WebSocket connect, so suspensions, bans, deactivation and deletion take effect immediately.
- Rate limits cover registration, login (per IP and per account), codes sent, password resets, chat messages (30 per minute), reports (10 per hour), photo uploads (30 per hour) and admin login.
- The backend refuses to start with a missing, short or placeholder `JWT_SECRET`. Responses carry `Referrer-Policy: no-referrer` alongside Spring Security's default headers.

## Clients

- **Mobile app** (`mobile-app/lib`): `app/` holds the app root and router. `core/` holds config, networking, the theme and design tokens, and shared widgets. `features/<feature>/{data,presentation}` holds each feature. State management uses Riverpod.
- **Admin panel** (`admin-panel/src/app`): `core/` holds the API client and services. `features/` holds lazy-loaded pages. Components are standalone and use signals with OnPush change detection.

## Local infrastructure notes

- **MinIO image:** MinIO stopped publishing official community Docker images in 2025, so `docker-compose.yml` uses Chainguard's build of the MinIO server, pinned by digest. The backend talks to it through the standard S3 API, so the storage server can be replaced without code changes.
