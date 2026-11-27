# API reference

The base path is `/api/v1`. Every response uses the envelope `{ success, data?, error?, timestamp }` (see [ARCHITECTURE.md](ARCHITECTURE.md)). The interactive docs at `/swagger-ui.html` are generated from the code and are always current.

Authenticated endpoints need `Authorization: Bearer <accessToken>`.

## Authentication (public)

| Method and path | Body | Result |
|---|---|---|
| `POST /auth/register` | `identifier` (email, or phone in `+countrycode` format), `password`, `acceptTerms: true` | `201` code challenge |
| `POST /auth/register/verify` | `challengeId`, `code` | Tokens: the account is active and signed in |
| `POST /auth/otp/resend` | `challengeId` | New code challenge (60-second cooldown) |
| `POST /auth/login` | `identifier`, `password` | `AUTHENTICATED` with tokens, or `VERIFICATION_REQUIRED` with a challenge |
| `POST /auth/refresh` | `refreshToken` | New tokens. The old refresh token stops working. |
| `POST /auth/logout` | `refreshToken` | Ends that session |
| `POST /auth/password/forgot` | `identifier` | Code challenge (the same response whether or not the account exists) |
| `POST /auth/password/reset` | `challengeId`, `code`, `newPassword` | Password changed. Signs out every session. |

A code challenge is `{ challengeId, channel: EMAIL | SMS, maskedDestination, expiresAt, resendAvailableAt }`.
Passwords need at least 8 characters, including a letter and a number (72 bytes at most).

## Account and profile (authenticated)

| Method and path | Purpose |
|---|---|
| `GET /me` | Account: id, email or phone, status, verification flags |
| `GET /me/profile` | Everything for "My profile": basics, photos, interests, preferences, location and `completion` |
| `PUT /me/profile` | Basics: `displayName`, `birthDate` (18+), `gender`, optional `bio`, `education`, `profession`, `relationshipGoal` |
| `PUT /me/preferences` | `minAge`, `maxAge`, `maxDistanceKm` (1–500), `interestedIn` (1 or more genders), `relationshipGoals` |
| `GET /interests` | The interest catalog |
| `PUT /me/interests` | `interestIds`: 3 to 10, replaces the current selection |
| `PUT /me/location` | `latitude`, `longitude`, `city`. Stored rounded to about 1 km. Basics must exist first. |

All `PUT` endpoints return the updated `GET /me/profile` body. A profile is **complete**, which makes it eligible for discovery in Phase 4, when it has basics, at least 1 photo, 3 or more interests, preferences and a location.

## Photos (authenticated)

| Method and path | Purpose |
|---|---|
| `GET /me/photos` | My photos in order. `url` is the content path below. |
| `POST /me/photos` | `multipart/form-data`, field `file`: JPEG or PNG, up to 10 MB, at most 6 photos |
| `DELETE /me/photos/{id}` | Remove a photo. The next one becomes the main photo if needed. |
| `PUT /me/photos/order` | `photoIds`: all of my photo ids in the new order. The first is the main photo. |
| `GET /photos/{id}` | Image bytes (`image/jpeg`) for the owner, or for anyone allowed to see the owner (see "Who can see whom" below). "Matches only" photos need an active match. Otherwise `404`. |

## Discovery and matching (Phase 4, authenticated)

| Method and path | Purpose |
|---|---|
| `GET /discover?limit=20` | People to like or pass on, highest compatibility first (at most 50). Requires a complete profile. |
| `GET /recommendations/daily` | `{ date, picks }`: up to 10 top picks, chosen once per UTC day. Answered picks drop out. |
| `POST /swipes` | `targetUserId`, `action: LIKE or PASS`. Returns `{ action, matched, matchId }`. |
| `GET /likes/received` | People who liked me and are waiting for my answer, newest first |
| `GET /matches` | `[{ matchId, matchedAt, profile }]`, newest first |
| `DELETE /matches/{matchId}` | Unmatch. Neither person is shown to the other again. |
| `GET /users/{userId}` | `{ profile, likedYou, matchId }` for someone I'm allowed to see, otherwise `404` |

A **profile card** contains `userId`, `displayName`, `age`, `city`, `distance`, `bio`, `education`, `profession`, `relationshipGoal`, `verified`, `photos`, `interests` (`shared: true` marks the ones I chose too) and `compatibility { score, reasons }`. `age` and `distance` are left out when the person hides them. `distance` is always a bucket such as "Less than 5 km away", never coordinates or an exact figure.

**Who appears in discovery:** active accounts with a complete, public profile. Both people's gender preferences, age ranges and distance limits must match, and the viewer's relationship goals if set. People already liked, passed, matched or unmatched are excluded, as are blocks in either direction.

**Who can see whom** (profiles and photos): the account is active and complete, neither person has blocked the other, and the profile is public, or the two have an active match, or the person liked the viewer.

**Compatibility (0–100):** 8 points per shared interest (up to 40), 25 for the same relationship goal (12 if compatible), up to 20 for distance, and up to 15 for a small age gap. The top 3 contributions are returned as reasons. Reasons never mention distance or age when the person hides them.

## Error codes added in Phase 4

`PROFILE_INCOMPLETE` (409: finish your profile before discovering or liking), `ALREADY_SWIPED` (409).

## Error codes added in Phase 3

`ACCOUNT_ALREADY_EXISTS`, `INVALID_CREDENTIALS`, `ACCOUNT_SUSPENDED`, `ACCOUNT_BANNED`, `INVALID_REFRESH_TOKEN`, `OTP_INVALID`, `OTP_EXPIRED`, `OTP_ATTEMPTS_EXCEEDED`, `OTP_RESEND_TOO_SOON`, `OTP_DELIVERY_FAILED`, `SMS_UNAVAILABLE`, `PROFILE_NOT_FOUND`, `AGE_REQUIREMENT_NOT_MET`, `INVALID_INTEREST`, `PHOTO_LIMIT_REACHED`, `INVALID_IMAGE`, `STORAGE_UNAVAILABLE`, `PAYLOAD_TOO_LARGE`, and `RATE_LIMITED`, which is now used for auth limits.

## Chat and notifications (Phase 5, authenticated)

| Method and path | Purpose |
|---|---|
| `GET /matches/{matchId}/messages?before=&limit=` | Messages, newest first. Pass `before` (a `createdAt`) for older pages. |
| `POST /matches/{matchId}/messages` | `{ clientMessageId, type: TEXT, body }` or `{ clientMessageId, type: ICEBREAKER, icebreakerId }`. Retrying with the same `clientMessageId` is safe. |
| `POST /matches/{matchId}/messages/voice` | Multipart `file` (M4A/AAC or Ogg, up to 2 MB), with query parameters `clientMessageId` and `durationMs` (up to 120000) |
| `GET /messages/{id}/audio` | Voice message audio (participants only) |
| `POST /matches/{matchId}/read` | Mark the other person's messages as read |
| `GET /icebreakers` | Three suggested opening questions |
| `GET /notifications`, `GET /notifications/unread-count` | In-app notifications |
| `POST /notifications/{id}/read`, `POST /notifications/read-all` | Mark notifications read |
| `POST /me/devices`, `POST /me/devices/remove` | Register or forget a push token (`{ token, platform }`) |

`GET /matches` items now also include `lastMessage` and `unreadCount`.

**Live events:** STOMP over WebSocket at `/ws`. Send `CONNECT` with `Authorization: Bearer <accessToken>`, then subscribe to `/user/queue/events`. Each event is `{ type: MESSAGE | READ | NOTIFICATION, data }`.

## Safety, privacy, verification, account, Premium, date ideas (Phase 6, authenticated)

| Method and path | Purpose |
|---|---|
| `POST /blocks` `{ userId }`, `DELETE /blocks/{userId}`, `GET /blocks` | Block, unblock, and list the people you blocked |
| `POST /reports` | `{ userId, reason, details?, messageId?, alsoBlock? }` |
| `GET /me/privacy`, `PUT /me/privacy` | `{ visibility: PUBLIC, MATCHES_ONLY or HIDDEN, showAge, showDistance }` |
| `PUT /me/photos/{id}/privacy` | `{ privacy: PUBLIC or MATCHES_ONLY }` |
| `GET /me/verification`, `POST /me/verification` | Verification status, or submit a selfie (multipart `selfie`) for manual review |
| `POST /me/deactivate` | Hide your profile and sign out everywhere. Signing in again reactivates it. |
| `POST /me/delete` | `{ password }`: permanently delete the account |
| `GET /me/export` | All of your data as JSON |
| `GET /premium/plans`, `GET /me/premium` | Plans; your status, entitlements, and whether payments are available |
| `POST /premium/checkout` | `{ planId }`: creates a Razorpay order. Returns `503 PAYMENTS_UNAVAILABLE` when payments aren't configured. |
| `POST /webhooks/razorpay` | Called by Razorpay (public, checks `X-Razorpay-Signature`) |
| `GET /matches/{matchId}/date-ideas` | Public venues near you |

`GET /likes/received` now returns `{ count, locked, profiles }`. While `locked` is true, `profiles` is empty.

## Admin API (Phase 7, admin token)

Base path `/api/v1/admin`. Sign in with `POST /auth/login` `{ email, password }`, which returns `{ accessToken, expiresAt, admin }`.

| Area | Endpoints | Roles |
|---|---|---|
| Me, dashboard | `GET /me`, `GET /dashboard` | All |
| Users | `GET /users?q=&status=&page=`, `GET /users/{id}`, `POST /users/{id}/actions` `{ action: WARN, SUSPEND, BAN or REINSTATE, note }` | Read: all. Actions: moderator+. `BAN`: super admin only. |
| Photos | `GET /photos/{id}`, `POST /photos/{id}/moderation` `{ status }` | Read: all. Moderate: moderator+. |
| Verifications | `GET /verifications?status=`, `GET /verifications/{id}/selfie`, `POST /verifications/{id}/decision` `{ approve, reason }` | Decide: moderator+ |
| Reports | `GET /reports?status=`, `GET /reports/{id}`, `POST /reports/{id}/assign`, `POST /reports/{id}/close` `{ outcome, note }` | Act: moderator+ |
| Content | `GET`, `POST` and `PUT` on `/content/icebreakers`, `/content/interests`, `/content/date-ideas` | Edit: moderator+ |
| Plans | `GET`, `POST` and `PUT` on `/plans` | Super admin |
| Admins | `GET`, `POST` and `PUT` on `/admins` | Super admin |
| Audit log | `GET /audit?action=&page=` | Super admin |

## Error codes added in Phases 5–7

`INVALID_AUDIO`, `INVALID_ICEBREAKER`, `VERIFICATION_PENDING`, `ALREADY_VERIFIED`, `PAYMENTS_UNAVAILABLE`, `ALREADY_PREMIUM`, `DAILY_LIKE_LIMIT`.
