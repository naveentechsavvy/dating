# Dating App

A full-stack dating application: a **mobile app** for members (Android, iOS and the web), a **backend API**, and an **admin panel** for moderators.

People sign up, build a profile, discover compatible people nearby, match when the interest is mutual, and chat in real time with text and voice messages. Moderators review selfies and reports, manage users and content, and every admin action is recorded in an audit log.

> "Dating App" and "Admin Panel" are placeholder names. No brand has been chosen yet.

---

## Contents

1. [Project status](#1-project-status)
2. [What the product does](#2-what-the-product-does)
3. [How it works](#3-how-it-works)
4. [Project structure and technology](#4-project-structure-and-technology)
5. [Getting started (first time)](#5-getting-started-first-time)
6. [Daily start and stop](#6-daily-start-and-stop)
7. [Testing on a phone](#7-testing-on-a-phone)
8. [Configuration reference](#8-configuration-reference)
9. [Automated tests](#9-automated-tests)
10. [Known limitations and next steps](#10-known-limitations-and-next-steps)
11. [More documentation](#11-more-documentation)

---

## 1. Project status

The project was built in nine phases. **All nine are built.** Phases 3–9 are waiting for final review.

| Phase | Scope | Status |
|---|---|---|
| 1 | Workspace, architecture, database schema, plan | ✅ Done |
| 2 | Project setup: backend, Flutter, Angular, Docker, Flyway | ✅ Done and reviewed |
| 3 | Sign-up and sign-in (codes by email/SMS), JWT sessions, password reset, profiles, photos, preferences, interests, location | ✅ Done |
| 4 | Liking and passing, mutual matches, compatibility score with reasons, daily picks, "Likes you", explore | ✅ Done |
| 5 | Real-time chat, icebreakers, voice messages, notifications and push | ✅ Done |
| 6 | Selfie verification, privacy, block and report, deactivate/delete/export, Premium (no fake payments), date ideas | ✅ Done |
| 7 | Admin panel: sign-in, dashboard, users, verifications, reports, content, plans, admins, audit log, roles | ✅ Done |
| 8 | Hardening, full test runs, build checks, documentation | ✅ Done |
| 9 | Engagement and safety: swipe gestures, prompts, likes with comments, Super Likes, Undo, Boost, "Active today", photos in chat, "Are you sure?" warning, share a date plan, hide from contacts, flagged accounts, "Marriage" goal, profile tips, dark mode, typing indicator, message reactions | ✅ Done |

**Since then:**
- The app also runs in a browser (Chrome or Edge) for quick testing.
- A fixed verification code is available for local testing.
- Onboarding, profile and admin dashboard screens were redesigned.
- Firebase push notifications are connected on Android.
- Premium prices were lowered to ₹100 a month and ₹260 for three months.

### What works today, and what still needs your accounts

| Works now | Needs setup before it works |
|---|---|
| Everything in the app and admin panel listed below | **Buying Premium:** needs Razorpay keys, plus a checkout screen in the app (not built yet) |
| Email codes (delivered to Mailpit locally) | **Real SMS:** no SMS provider is connected. Phone codes are printed in the backend log |
| Push notifications on Android (Firebase project `dating-app-ad039`) | **Push on iOS and the web:** needs extra Firebase setup |
| Running on your PC and phone over Wi-Fi | **Public use:** needs a server, a domain and HTTPS ([section 10](#10-known-limitations-and-next-steps)) |

Nothing has been committed to git yet.

---

## 2. What the product does

### 2.1 Mobile app (for members)

**Account**
- Sign up with an **email or a phone number** and a password (at least 8 characters, with a letter and a number), then confirm with a **6-digit code**.
- Sign in, sign out, and reset a forgotten password with a code.
- Stay signed in. Sessions renew themselves in the background.

**Profile (5-step onboarding)**
1. **About you:** first name, date of birth (18+ only), gender, and optionally what you're looking for (including **Marriage**), a bio, work and education.
2. **Photos:** 1 to 6 photos from the camera or gallery. The first is the main photo. Any photo can be set to "matches only".
3. **Interests:** choose 3 to 10 from 55 interests in 9 categories.
4. **Who you want to meet:** genders, age range, maximum distance, and optionally relationship goals.
5. **Location:** approximate location (rounded to about 1 km) and the city shown on your profile.

After onboarding:
- **Prompts:** answer up to 3 prompts such as "My perfect Sunday is…". Others can like an answer and reply to it.
- **Profile tips:** "Make your profile stand out" suggests what's missing (more photos, a prompt, a bio, verification), each linking to where you fix it.

**Meeting people**
- **Today's picks:** up to 10 best matches, chosen once a day.
- **Explore:** everyone who fits your preferences, best matches first.
- **Profile cards:** photos, age, city, a distance range (never an exact distance), bio, prompts, interests (shared ones highlighted), a verified badge, **"Active today"** (unless the person hides it), and a **compatibility score with the reasons** behind it, for example "You both like Hiking".
- **Swipe or tap:** drag the card **right to Like** or **left to Pass** (it tilts and shows LIKE / NOPE), or use the buttons. Tap the left or right side of a photo to see the next one. When two people like each other, it's a **match**.
- **Like with a comment:** tap the heart on a photo or a prompt answer and add a message. The comment shows on your profile to them, and becomes the first message in the chat when you match.
- **Super Like:** 1 a day free (5 with Premium). The other person sees a star and "Super Liked you" on your card, so they know before they decide.
- **Undo** (Premium): take back your last pass.
- **Boost** (Premium): be shown first in other people's Discover for 30 minutes, once a day. Discovery rules still apply.
- **Likes you:** free accounts see how many people like them; Premium shows who, Super Likes first, with their comments.

**Chat**
- **Real-time messages** with matches, plus read receipts, unread counts and a live **"typing…"** indicator.
- **Message reactions:** long-press the other person's message to react with ❤️ 😂 😮 😢 👍 🔥 (double-tap for ❤️; choose it again to remove it). They get a push notification.
- **Icebreakers:** suggested opening questions to start a conversation.
- **Voice messages** up to 2 minutes. Recording works on Android and iOS; playback works everywhere.
- **Photos:** send a photo from the gallery or camera. Like profile photos, its hidden data (including GPS location) is removed. Tap to view it full screen.
- **"Are you sure?":** a message that looks hurtful (insults, threats, abuse, in English and common Hindi/Tamil words) asks before sending. You can edit it or send it anyway; sending anyway counts toward the admin "flagged accounts" rules.
- **Share my date plan:** from the chat menu, send who, when and where to a friend through WhatsApp, SMS or any app, with "check on me if you don't hear from me". Nothing is sent to the match or to our server.
- **Date ideas:** suggested public venues near you, shown inside a chat.
- **Unmatch** at any time. Neither person sees the other again.

**Notifications**
- An in-app bell for new likes, matches, verification results, and account and Premium updates.
- **Push notifications** on Android while the app is in the background. Tapping one opens the right chat or the notification list. Push text never includes names or message content, because it appears on the lock screen.

**Safety and privacy**
- **Block:** hides both people from each other everywhere and ends any match. The other person isn't told.
- **Report** a profile or a message, with a reason and optional details, and optionally block at the same time.
- **Privacy:** profile visibility (public, matches only, or hidden), and whether your age, distance and activity ("Active today") are shown. Turning off "Show me in Discover" works like an incognito mode: only people you like, and your matches, can see you.
- **Hide me from my contacts** (Android/iOS): people whose numbers are in your phone's contacts don't see you, and you don't see them. Numbers are never stored, only keyed hashes that can't be turned back into numbers.
- **Selfie verification:** submit a selfie for a moderator to compare with your photos. It's a manual review; the app never claims automatic liveness detection.

**Appearance**
- **Light, Dark or System** (Settings → Appearance). System follows the phone. The choice is remembered on the device.

**Your account**
- **Deactivate:** hides your profile and signs you out everywhere. Signing in again reactivates it.
- **Delete:** permanently removes the account and personal data. Requires your password.
- **Download my data:** everything stored about you, as JSON.
- **Premium:** see plans and your status. Purchasing switches on when payments are configured.

**Premium plans** (the admin panel can change them)

| Plan | Price | Includes |
|---|---|---|
| Free | ₹0 | 50 likes and 1 Super Like per day, and a count of how many people like you |
| Premium · 1 month | **₹100** | Unlimited likes, 5 Super Likes a day, see everyone who likes you, Undo, and a daily Boost |
| Premium · 3 months | **₹260** (save 13%) | Same as 1 month |

### 2.2 Admin panel (for moderators)

There are three roles:

| Role | Can do |
|---|---|
| **Support** | Read everything |
| **Moderator** | Support, plus: review selfies and reports, approve or reject photos, warn, suspend and reinstate users, and edit content |
| **Super admin** | Moderator, plus: ban users, edit Premium plans, manage admin accounts, and read the audit log |

There is always at least one active super admin.

| Page | What it's for |
|---|---|
| **Dashboard** | "Needs attention" queues (selfies waiting, open reports, flagged accounts), community figures, and a sign-ups chart for the last 14 days |
| **Users** | Search by name, email or phone, filter by status, open a user's details and photos, and warn, suspend, ban or reinstate them with a note |
| **Verifications** | Compare each selfie with the person's photos, then approve or reject it with a reason |
| **Reports** | A queue of reports with the evidence captured at the time. Assign a report to yourself and close it with an outcome |
| **Flagged** | Accounts found by automatic rules: 100+ likes in an hour, reported by 3+ people in 30 days, 3+ messages sent after a "may be hurtful" warning in 7 days, or the same long message pasted into 5+ chats in 24 hours. A flag never acts on its own; a moderator reviews it |
| **Content** | Edit icebreaker questions, profile prompts, the interest catalog, and date ideas (venues by city) |
| **Plans** | Create and edit Premium plans: price in rupees, length, features (unlimited likes, see who likes you, Undo, Boost), and active/inactive |
| **Admins** | Create admin accounts and change roles |
| **Audit log** | Every admin action: who did what, to what, and when |

A suspension or ban takes effect **immediately**, on the person's next action.

---

## 3. How it works

### 3.1 The big picture

```
  Mobile app (Flutter)          Admin panel (Angular)
  Android · iOS · Web           browser
        │  HTTPS + JSON               │ HTTPS + JSON
        │  WebSocket (live chat)      │
        └──────────────┬──────────────┘
                       ▼
            Backend API (Spring Boot)
            one deployable "modular monolith"
        ┌──────────┬──────────┬──────────┬───────────────┐
        ▼          ▼          ▼          ▼               ▼
   PostgreSQL   Valkey     MinIO      Mailpit /      Firebase Cloud
   + PostGIS   (rate      (photos,    SMTP          Messaging (push)
   (all data)  limits)    voice,      (email codes)
                          selfies)
```

- The **backend** is the single source of truth. Every rule is enforced there, never only in the app: who can see whom, blocks, matches, privacy, limits and roles.
- The **mobile app** and **admin panel** are clients. They only show data and send requests.
- **PostgreSQL** stores everything. **PostGIS** handles "people within X km". **Flyway** migrations own the database structure.
- **Valkey** (a Redis-compatible store) counts requests for rate limits.
- **MinIO** stores files privately. The API serves them only to people allowed to see them.

### 3.2 Backend modules

The backend is one application split into modules (packages under `com.datingapp`). Each follows **controller → service → repository**, with DTOs at the API boundary.

| Module | Responsibility |
|---|---|
| `auth` | Sign-up, codes, sign-in, tokens, password reset |
| `user`, `profile`, `media` | Accounts, profiles, preferences, interests, photos, location |
| `matching`, `explore` | Likes and passes, matches, visibility rules, discovery, daily picks, compatibility |
| `chat`, `notification` | Messages, voice, icebreakers, notifications, push |
| `safety`, `verification` | Blocks, reports, selfie review |
| `premium`, `dates`, `account` | Plans, payments, date ideas, deactivate/delete/export |
| `admin` | Admin sign-in, roles, dashboard, moderation, audit log |
| `common`, `config` | Error handling, response format, security, rate limits, WebSocket |

Every response has the same shape: `{ success, data?, error?: { code, message, fieldErrors?, requestId? }, timestamp }`.

### 3.3 Sign-up, sign-in and sessions

1. **Sign-up:** the app sends email or phone and password. The server creates a pending account and sends a 6-digit code: by email through SMTP (Mailpit locally), or for phones, printed in the server log because no SMS provider is connected.
2. **Verify:** codes are stored only as hashes, are valid for 10 minutes, and allow 5 attempts. A new code can be sent after 60 seconds.
3. **Tokens:** a correct code activates the account and returns:
   - an **access token** (JWT, valid 15 minutes) sent with every request
   - a **refresh token** (valid 30 days, stored only as a hash). It is **replaced on every use**, and reusing an old one ends that whole sign-in (theft detection).
4. **Security details:**
   - Wrong-password and unknown-account sign-ins look identical, including timing, so nobody can probe which emails are registered.
   - Rate limits cover sign-ups, sign-ins, codes and password resets.
   - Every request also checks that the account is still active, so suspensions apply instantly.

The app stores tokens in the device's secure storage and refreshes them automatically.

### 3.4 Profiles, photos and location

- **Photos** must be JPEG or PNG, up to 10 MB and at least 200×200. The server **re-encodes every photo** to remove hidden data, including GPS location, rotates it correctly, and resizes it to at most 1600 px.
- Photos are stored **privately**. The app fetches them through the API, which checks permission on every request.
- **Location** is rounded to about 1 km before it's saved. Other people only ever see a city name and a distance range such as "Less than 5 km away".
- A profile is **complete**, and appears in discovery, once it has basics, at least 1 photo, 3+ interests, preferences and a location.

### 3.5 Discovery, compatibility and matching

**Who appears in your feed:**
- active accounts with a complete, public profile
- **both** people fit each other's gender preferences and age ranges
- within **both** people's distance limits
- your relationship goals, if you set any
- not already liked, passed, matched or unmatched
- no block in either direction

**Compatibility score (0–100):**

| Factor | Points |
|---|---|
| Shared interests | 8 each, up to 40 |
| Same relationship goal | 25 (12 if compatible) |
| Distance | up to 20 (closer is higher) |
| Age gap | up to 15 (smaller is higher) |

The top three reasons are shown on the card. Reasons never mention age or distance when the person has hidden them.

**Daily picks** are chosen once per day (UTC) and stay the same all day.

**Matching:** a like is checked against the other person's like inside a database lock, so two people liking each other at the same instant still get exactly one match.

**Who can see whom** (profiles and photos): the account must be active and complete, and there must be no block either way. Beyond that, the profile must be public, **or** the two must have a match, **or** the person liked you. "Matches only" photos need a match.

### 3.6 Chat and live updates

- Messages are **sent through the normal API**. A client-generated id makes retries safe from duplicates.
- The server then **pushes live events** over a WebSocket (STOMP at `/ws`):
  - `MESSAGE` (new message)
  - `READ` (read receipt)
  - `TYPING` (the other person is typing; nothing is stored, and the app sends it at most every 3 seconds)
  - `REACTION` (a reaction was added or removed)
  - `NOTIFICATION` (likes, matches and so on)
- A connection must sign in with a valid token, and can only listen to its own events.
- **Voice messages:** M4A/AAC or Ogg, up to 2 MB and 2 minutes, available only to the two people in the chat.

### 3.7 Notifications and push

- Each notification is **saved** (for the bell list), **sent live** over the WebSocket, and **pushed through Firebase** to the person's Android phones.
- **How push works:**
  1. After sign-in, the app asks for permission, gets a push token from Firebase, and registers it with the backend.
  2. On sign-out, the token is removed, so the next person using the phone doesn't get the previous account's notifications.
  3. The backend sends pushes with its Firebase service-account key (FCM HTTP v1). It drops tokens that Firebase reports as no longer valid.
- New-message pushes aren't saved as notifications, because chats have their own unread counts.

### 3.8 Safety, privacy and accounts

- **Reports** copy the reported profile and message into the report ("evidence snapshot"), so the evidence survives later edits or deletion.
- **Deleting an account** happens in one database transaction:
  - Personal data, photos and conversations are removed, and the account row is anonymised.
  - Payment records and reports are kept.
  - Stored files are deleted once the transaction succeeds.

### 3.9 Premium and payments

- The app shows plans from the server. Purchasing uses **Razorpay**: the server creates an order, and the subscription becomes **active only when Razorpay's webhook arrives** with a valid signature, for the plan's exact amount and currency.
- Duplicate webhooks are applied only once. **No payment success is ever simulated.**
- Without Razorpay keys, the app clearly says purchasing isn't available yet.

### 3.10 Admin access

- Admins have **separate accounts and separate tokens** (valid 2 hours) that can't be used on member APIs. Member tokens don't work on the admin API either.
- Each admin request checks the role and that the admin is still active.
- Every admin change is written to the **audit log** in the same transaction as the change.

---

## 4. Project structure and technology

```
dating-app/
├── backend/          Spring Boot API             Java 21, Spring Boot 4.2, Spring Security, JPA, Flyway
├── mobile-app/       Member app                  Flutter 3.44, Riverpod, go_router, Dio, Firebase Messaging
├── admin-panel/      Moderation web app          Angular 22, TypeScript, signals, Vitest
├── infrastructure/   Local services              Docker Compose: PostgreSQL 17 + PostGIS 3.5, Valkey 8.1,
│                                                 MinIO, Mailpit · .env (secrets, git-ignored)
└── documentation/    ARCHITECTURE.md · DATABASE.md · API.md
```

### Technology stack: what we use and why

**Backend** (`backend/`, built with the Maven wrapper)

| Technology | Used for | Why we chose it |
|---|---|---|
| Java 21 | Language | Long-term-support version: stable, fast, and supported for years. |
| Spring Boot 4.2 (Spring MVC) | REST API server (embedded Tomcat) | The most widely used Java framework. Security, database, WebSocket and mail come built in. Well documented and easy to hire for. |
| Spring Security + OAuth2 Resource Server | JWT sign-in for members and admins, role-based access | Battle-tested security instead of writing our own. Separate token audiences mean a member's token can never open admin APIs. |
| JWT access and refresh tokens | Staying signed in | The server doesn't need to store sessions, and it works for both mobile and web. Access tokens last only 15 minutes, which limits damage if one leaks. Refresh tokens are stored only as hashes. |
| BCrypt | Hashing passwords and codes | Slow on purpose, so stolen hashes are hard to crack. It's the standard choice. |
| Spring Data JPA + Hibernate 7 | Database access | Less hand-written SQL for everyday reads and writes. Native SQL is still used where PostGIS speed matters. |
| Bean Validation | Checking request data | Rules sit on the request objects (`@NotBlank`, `@Size`...), so bad input is rejected before it reaches the business logic. |
| Flyway | Database migrations (V1–V6) | Every schema change is a numbered file, so every machine and server gets exactly the same database automatically at startup. |
| Spring WebSocket + STOMP | Live chat, typing, read receipts and live notifications | Messages arrive instantly without the app asking repeatedly. STOMP adds per-user channels, so the server can send to one person. |
| Spring Data Redis (Valkey) | Rate limits for sign-in and code requests | Fast counters that expire on their own and are shared by all backend servers. They stop password guessing and code spam. |
| Spring Mail | Sending email codes | Built into Spring. Works with any SMTP provider: Mailpit locally, and Brevo, Amazon SES or similar in production. |
| AWS SDK v2 (S3 client) | Photo, selfie and voice storage | S3 is the industry-standard storage API. The same code works with MinIO locally and with AWS S3, Cloudflare R2 and others later, without changes. |
| springdoc-openapi | API docs at `/swagger-ui.html` | The docs are generated from the code, so they never go out of date. You can try every endpoint in the browser. |
| Spring Boot Actuator | Health check | Hosting platforms and monitoring tools use it to check the server is alive. |
| Firebase Cloud Messaging (HTTP v1) | Android push notifications | Free, and the practical way to reach Android phones when the app is closed. The backend calls it over HTTP, so it doesn't need the large Firebase Admin SDK. |
| Razorpay (webhook + HMAC-SHA256) | Premium payments | Popular in India, with UPI, cards and wallets. Premium activates only on a signed webhook from Razorpay, so nobody can fake a payment. |
| JUnit 5, MockMvc, Testcontainers | 125 automated tests | Tests run against real PostgreSQL/PostGIS, Valkey and MinIO in throwaway containers, so they catch real database bugs that mocks would miss. |

**Mobile app** (`mobile-app/`, Android, web, and iOS once built on a Mac)

| Technology | Used for | Why we chose it |
|---|---|---|
| Flutter 3.44 / Dart | App framework | One codebase for Android, iOS and web, with smooth, fast UI. About half the work of building separate apps. |
| flutter_riverpod 3 | State management | Safe, testable and checked by the compiler. Real services are easy to swap for fakes in tests. Chosen over GetX for a clearer structure. |
| go_router | Navigation and route guards | Made by the Flutter team. Handles redirects (not signed in → welcome screen, profile unfinished → onboarding) and web addresses. |
| dio | HTTP calls | Its interceptors attach the sign-in token and refresh it automatically when it expires. Better error handling and uploads than the basic `http` package. |
| flutter_secure_storage | Storing sign-in tokens | Uses the Android Keystore and iOS Keychain, so tokens aren't saved as plain text. |
| image_picker | Choosing photos and selfies | The official Flutter package for the camera and gallery on every platform. |
| geolocator | Phone location | Gets the location for "people near me" and handles permissions on each platform. |
| stomp_dart_client | Live chat connection | Speaks the same STOMP protocol as the backend. |
| record / audioplayers / path_provider | Voice messages | Records in a compact format, plays it back, and stores temporary files. |
| firebase_core + firebase_messaging | Push notifications | The official Firebase packages: they receive pushes and get the device's push token. |
| share_plus | Share my date plan | Opens the phone's own share sheet (WhatsApp, SMS…), so nothing about the date goes through our server. |
| flutter_contacts | Hide me from my contacts | Reads the address book only when the person turns the feature on. Not used in browsers. |
| Material 3 | UI design | Modern, accessible components built into Flutter, so no extra UI library is needed. Every colour comes from one light and one dark palette (`core/theme/app_colors.dart`), so dark mode covers every screen. |
| flutter_test, flutter_lints | 56 tests, code checks | Built into Flutter. The tests run whole flows (sign-up → onboarding → chat) without a phone. |

**Admin panel** (`admin-panel/`)

| Technology | Used for | Why we chose it |
|---|---|---|
| Angular 22 (standalone components, signals) | Admin web app | A complete framework (routing, forms, HTTP, testing) that suits data-heavy admin screens. Signals make screen updates fast and simple. |
| TypeScript 6 | Language | Type checking catches mistakes before the code runs. |
| RxJS | HTTP calls | Angular's built-in way to handle requests. |
| SCSS + inline SVG icons | Styling | No UI library or icon font to download, so the panel is smaller, faster and fully under our control. |
| Vitest + jsdom | 14 automated tests | Angular's default test runner. Fast, and it doesn't need a real browser. |
| Prettier | Code formatting | Formats the code consistently and automatically. |

**Infrastructure** (`infrastructure/docker-compose.yml`)

| Service | Used for | Why we chose it |
|---|---|---|
| Docker Desktop + Docker Compose | Running the local services | One command starts the database, storage, cache and email. The same setup can move to a server. |
| PostgreSQL 17 | Main database | Reliable and free. It enforces rules in the database itself, such as one match per pair and one active subscription per user. |
| PostGIS 3.5 | Distance search ("within X km") | The standard geo extension for PostgreSQL. A spatial index finds nearby people quickly, instead of calculating distances in Java. |
| Valkey 8.1 (Redis-compatible) | Rate-limit counters | Fully open source and Redis-compatible, without Redis's newer licence restrictions. |
| MinIO (Chainguard image, pinned by digest) | Private file storage | S3-compatible storage on your own machine, so local testing matches cloud storage. The Chainguard image is used because official MinIO images are no longer published. Pinning by digest means it can't change unexpectedly. |
| Mailpit | Test email inbox at http://localhost:8025 | Catches every email locally, so you can read codes without sending real emails. |

**External services**

| Service | Status | Why |
|---|---|---|
| Firebase (project `dating-app-ad039`) | Connected for Android push | Free, and needed for push on Android. |
| Razorpay | Code ready, needs keys | A common Indian payment gateway with UPI. |
| SMS provider | Not chosen yet. Codes are logged locally (the dev fixed code is `123456`) | Real phone codes need a paid provider, such as MSG91 or Twilio. |

**Mobile app** (`mobile-app/lib`):
- `app/` holds the app root and routes.
- `core/` holds networking, sign-in state, push, the theme and shared widgets.
- `features/` holds `auth`, `profile`, `explore`, `chat`, `notifications` and `settings`, each split into `data`, `application` and `presentation`.

**Admin panel** (`admin-panel/src/app`):
- `core/` holds the API client, admin auth and the admin API.
- `features/` holds one folder per page.
- `shared/` holds icons, secure images and formatting.

**Database:** schema changes are made only through new Flyway migrations, which run automatically when the backend starts. A migration that has already been applied is never edited. See [DATABASE.md](documentation/DATABASE.md).

| Migration | Contents |
|---|---|
| V1 | Enable PostGIS |
| V2 | The 27 core tables |
| V3 | 55 interests in 9 categories |
| V4 | Chat index and 20 icebreaker questions |
| V5 | Premium plans and the like-limit index |
| V6 | Lower Premium prices (₹100 / ₹260) |
| V7 | Prompts, Super Likes, like comments, chat photos, activity, boost, hidden contacts, "Marriage" goal |
| V8 | Message reactions |

---

## 5. Getting started (first time)

### Prerequisites

| Tool | Notes |
|---|---|
| Java 21 | The backend ships the Maven wrapper (`mvnw.cmd`) |
| Flutter 3.44+ and the Android SDK | Run `flutter doctor --android-licenses` once |
| Node.js 24 and npm | Use the Angular CLI through `npx ng`. The global CLI 19 doesn't support Node 24 |
| Docker Desktop | Must be running before you start anything |

### One-time setup

```
cd C:\Users\gowtham\dating-app\infrastructure
copy .env.example .env
```
Then open `.env` and replace every `CHANGE_ME` value with a strong secret.
- `JWT_SECRET` must be at least 32 characters. The backend refuses to start with a placeholder.
- `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` create the first super admin.

Install the client packages once:
```
cd C:\Users\gowtham\dating-app\admin-panel
npm install

cd C:\Users\gowtham\dating-app\mobile-app
flutter pub get
```

**Firebase (for Android push), already done for this machine:**
- `mobile-app/android/app/google-services.json` comes from the Firebase console (Android app `com.datingapp.dating_app`).
- `infrastructure/secrets/firebase-service-account.json` is the service-account key (Project settings → Service accounts → Generate new private key).
- In `.env`: `FCM_SERVICE_ACCOUNT_FILE=../infrastructure/secrets/firebase-service-account.json`
- Both files are git-ignored. Never share the service-account key.

---

## 6. Daily start and stop

**Start:** open **Docker Desktop** and wait for "Engine running". Then use one terminal per step.

```
:: 1. Local services (this terminal can be closed afterwards)
cd C:\Users\gowtham\dating-app\infrastructure
docker compose up -d

:: 2. Backend (keep open; wait for "Started BackendApplication")
cd C:\Users\gowtham\dating-app\backend
mvnw.cmd spring-boot:run

:: 3. Admin panel (keep open)
cd C:\Users\gowtham\dating-app\admin-panel
npx ng serve

:: 4. App in the browser (keep open; port 5000 is required)
cd C:\Users\gowtham\dating-app\mobile-app
flutter run -d chrome --web-port 5000
```

| What | Address |
|---|---|
| App (browser) | http://localhost:5000 |
| Admin panel | http://localhost:4200, signing in with `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` from `.env` |
| Email codes (Mailpit) | http://localhost:8025 |
| API docs (Swagger) | http://localhost:8080/swagger-ui.html |
| Backend health | http://localhost:8080/actuator/health |
| MinIO console | http://localhost:9001 |

**Verification codes:** with `OTP_DEV_FIXED_CODE=123456` in `.env`, every code is `123456`. This is for local development only, and the backend refuses it unless SMS is in mock mode. Without it, email codes go to Mailpit, and phone codes are printed in the backend console as `[MOCK SMS - development only]`.

**Startup log lines to expect:**
- `Push notifications are on: Firebase project dating-app-ad039`
- A warning that `OTP_DEV_FIXED_CODE` is set (expected locally)

**Stop:** press `Ctrl+C` in each terminal, then:
```
cd C:\Users\gowtham\dating-app\infrastructure
docker compose stop
```
Your data is kept. **Never run `docker compose down -v`**, because the `-v` deletes all data.

**Common problems**

| Problem | Fix |
|---|---|
| `Port 8080 was already in use` | An older backend is still running. Close that terminal and start again |
| The app says "Can't reach the server" | The backend isn't running, or you started Flutter without `--web-port 5000` |
| Admin sign-in fails | Copy the email and password from `.env` exactly. Changing them later doesn't change an existing admin |

---

## 7. Testing on a phone

### 7.1 Android phone

The phone needs the backend running on your PC, on the **same Wi-Fi**.

1. **Once:** allow the backend through Windows Firewall. In PowerShell as Administrator:
   ```
   New-NetFirewallRule -DisplayName "Dating App backend 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow -Profile Private,Public
   ```
2. Find your PC's address with `ipconfig`: the IPv4 address under "Wireless LAN adapter Wi-Fi".
3. Check it from the phone's browser: `http://<PC-IP>:8080/actuator/health` should show `{"status":"UP"}`.
4. Build the app with that address:
   ```
   cd C:\Users\gowtham\dating-app\mobile-app
   flutter build apk --debug --dart-define=API_BASE_URL=http://<PC-IP>:8080
   ```
5. Install `mobile-app\build\app\outputs\flutter-apk\app-debug.apk` on the phone. Allow "install unknown apps" if asked.
6. **Or**, with USB debugging on: `flutter run --dart-define=API_BASE_URL=http://<PC-IP>:8080`

**Notes:**
- Use a **debug** build. Release builds only allow HTTPS.
- Rebuild if the PC's Wi-Fi address changes.
- The Android emulator reaches the PC at `http://10.0.2.2:8080`, which is the default, so no `--dart-define` is needed there.

**A good end-to-end test:** create account A on the phone and account B in the browser, with opposite gender preferences, nearby, and in matching age ranges. Like each other to match, chat, and send a voice message from the phone. Put the phone app in the background and send a message from the browser: a push notification should arrive. Then suspend A in the admin panel; the phone loses access on its next action.

### 7.2 iPhone and iOS Simulator

**Status:** the iOS project is set up, but the app **has not been built or run on iOS yet**, because iOS apps can only be built on a Mac. Treat the first iOS run as a test of the build itself.

What's already in place (`mobile-app/ios/`):
- Bundle ID `com.datingapp.datingApp`, minimum iOS 13.0 (this may need raising, see the table at the end of this section).
- Permission prompts for the camera, photo library, microphone, contacts and location (`ios/Runner/Info.plist`).
- Plain HTTP is allowed only to local addresses (`NSAllowsLocalNetworking`), so a debug build can reach the backend on your network.
- Push notifications are **off on iOS** on purpose (`core/push/push_messaging.dart`). Everything else works without Firebase on iOS.

**What you need**

| Item | Notes |
|---|---|
| A Mac | Recent macOS, able to run the current Xcode. Windows can't build iOS apps |
| Xcode (Mac App Store) | Open it once to accept the licence and install the iOS platform and Simulator |
| Flutter 3.44+ on the Mac | `flutter doctor` should show a green tick for Xcode |
| CocoaPods | `brew install cocoapods` (or `sudo gem install cocoapods`). Not needed if `flutter doctor` reports Swift Package Manager is in use |
| A free Apple ID | Only for a real iPhone. A free ID is enough; the installed app stops opening after 7 days and must be reinstalled |
| A USB cable | For the first install on a real iPhone |

**Where the backend runs.** Choose one:
- **On the Windows PC (simplest):** start it as in [section 6](#6-daily-start-and-stop) and open the firewall as in [7.1](#71-android-phone), steps 1–3. The Mac only builds the app. Use the PC's Wi-Fi address as `API_BASE_URL`, **even for the Simulator**, because `localhost` on the Mac doesn't reach the PC.
- **On the Mac:** copy the project, install Java 21 and Docker Desktop, then do the same steps as sections 5 and 6 with Mac commands (`cp .env.example .env`, `./mvnw spring-boot:run`). The Simulator can then use the default `http://localhost:8080`, so no `--dart-define` is needed. A real iPhone still needs the Mac's Wi-Fi address (System Settings → Wi-Fi → Details).

**Step 1: prepare the project (once, on the Mac)**
```
cd mobile-app
flutter pub get
flutter doctor
```
If you use CocoaPods, run `cd ios && pod install && cd ..`. `flutter run` also does this for you.

**Step 2a: run on the iOS Simulator**
```
open -a Simulator
flutter devices                      # note the simulator's id
flutter run -d <simulator-id>        # backend on the Mac
flutter run -d <simulator-id> --dart-define=API_BASE_URL=http://<PC-IP>:8080   # backend on the Windows PC
```
Simulator limits: no real camera (pick photos from the gallery instead, and drag images onto the Simulator to add them), set a location with **Features → Location → Custom Location**, and the microphone uses the Mac's.

**Step 2b: run on a real iPhone**
1. Connect the iPhone by USB, unlock it, and tap **Trust This Computer**.
2. Open `mobile-app/ios/Runner.xcworkspace` in Xcode (the `.xcworkspace`, not the `.xcodeproj`).
3. Select **Runner** → **Signing & Capabilities**. Tick **Automatically manage signing** and choose your Apple ID under **Team** (Xcode → Settings → Accounts to add it).
4. If Xcode says the bundle ID is taken, change it to something unique, such as `com.datingapp.datingApp.<yourname>`. Change it only in Xcode; nothing else depends on it while push is off on iOS.
5. On the iPhone (iOS 16+), turn on **Settings → Privacy & Security → Developer Mode** and restart when asked.
6. Run, from the `mobile-app` folder:
   ```
   flutter devices                   # note the iPhone's id
   flutter run -d <iphone-id> --dart-define=API_BASE_URL=http://<backend-IP>:8080
   ```
7. The first time, iOS blocks the app as "Untrusted Developer". Open **Settings → General → VPN & Device Management**, tap your Apple ID and choose **Trust**, then run again.
8. When the app asks to find devices on your **local network**, tap **Allow**, or it can't reach the backend. To change this later: Settings → Privacy & Security → Local Network.

Use a **debug** build (`flutter run` is debug by default). Release builds need HTTPS and a paid Apple Developer account.

**What to test on iOS**

Do the end-to-end test from 7.1 with the iPhone as account A, and also check:
- [ ] Sign up, enter the code (`123456` with the dev fixed code), and finish onboarding.
- [ ] The permission prompts appear and work: location, photo library, camera, microphone, contacts.
- [ ] Upload photos from the gallery and the camera, and do the selfie check (real iPhone only for the camera).
- [ ] Swipe, match, and chat in real time with the browser account (messages, typing indicator, reactions, photos).
- [ ] Record a voice message on the iPhone and play it in the browser, and the other way round.
- [ ] Share a date plan (the iOS share sheet opens).
- [ ] Hide from contacts → "Update from my contacts".
- [ ] Close and reopen the app: you are still signed in (tokens are kept in the iOS Keychain).
- [ ] Dark mode follows the iPhone's setting.
- [ ] **Expected:** no push notifications on iOS. New messages appear when you open the app.

**Common problems on iOS**

| Problem | Fix |
|---|---|
| `pod install` says a pod needs a higher minimum deployment target | The Firebase packages may need iOS 15 or later. In `ios/Podfile`, set `platform :ios, '15.0'`. In Xcode, set **Runner → General → Minimum Deployments** to 15.0. Then run `pod install` again |
| "Signing for Runner requires a development team" | Choose your Apple ID under **Team** (step 2b.3) |
| "Untrusted Developer" | Trust your Apple ID on the iPhone (step 2b.7) |
| "Can't reach the server" | Check `http://<backend-IP>:8080/actuator/health` in Safari on the iPhone. Check that you passed `--dart-define`, that Local Network is allowed, and that the PC firewall rule exists |
| The app stops opening after a week | Apps signed with a free Apple ID expire after 7 days. Run `flutter run` again |

**Push notifications on iOS (not set up yet).** These need a paid Apple Developer account. You would add an iOS app to the Firebase project `dating-app-ad039`, upload an APNs key, add `GoogleService-Info.plist` to `ios/Runner`, turn on the Push Notifications and Background Modes capabilities in Xcode, and enable iOS in `core/push/push_messaging.dart`. This is code work for a later phase.

---

## 8. Configuration reference

All settings live in `infrastructure/.env`, which is git-ignored and read automatically by the backend and Docker Compose. Only `.env.example` is committed.

| Variable | Purpose |
|---|---|
| `POSTGRES_*`, `VALKEY_*`, `MINIO_*`, `MAILPIT_*` | Local services: database, cache, file storage, test email |
| `JWT_SECRET` | Signs sign-in tokens. At least 32 characters, never a placeholder |
| `CORS_ALLOWED_ORIGINS` | Browser origins allowed to call the API: `http://localhost:4200` (admin) and `http://localhost:5000` (app on the web) |
| `OTP_MAIL_FROM` | Sender address for code emails |
| `OTP_SMS_MOCK_ENABLED` | `true`: phone codes are printed in the log (no SMS provider). `false`: phone sign-up is refused |
| `OTP_DEV_FIXED_CODE` | Local only: every code becomes this value. Requires the SMS mock |
| `S3_BUCKET` | Storage bucket for photos, voice and selfies |
| `FCM_SERVICE_ACCOUNT_FILE` | Firebase key path, relative to `backend/`. Empty means push is off |
| `PREMIUM_FREE_DAILY_LIKES` | Free likes per day (default 50) |
| `PREMIUM_LIKES_LIST_REQUIRES_PREMIUM` | `true`: free accounts see only a count of who likes them. Set `false` to show the list while testing |
| `PREMIUM_FREE_DAILY_SUPER_LIKES`, `PREMIUM_DAILY_SUPER_LIKES` | Super Likes per day for free and Premium accounts (defaults 1 and 5) |
| `CONTACTS_HASH_SECRET` | Secret for "Hide me from my contacts" (at least 32 random characters, e.g. `openssl rand -hex 32`). Empty turns the feature off. Don't change it later, or existing lists stop matching |
| `CONTACTS_DEFAULT_COUNTRY_CODE` | Calling code added to contact numbers saved without one (default 91, India) |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Payments. All three are needed to enable purchases. Webhook URL: `/api/v1/webhooks/razorpay` |
| `ADMIN_BOOTSTRAP_EMAIL`, `ADMIN_BOOTSTRAP_PASSWORD` | Creates the first super admin, only while no admin exists |
| `API_DOCS_ENABLED` | Set `false` to hide Swagger outside development |

The mobile app takes one build setting: `--dart-define=API_BASE_URL=...`. The defaults are `http://10.0.2.2:8080` on the Android emulator and `http://localhost:8080` in the browser or the iOS simulator.

---

## 9. Automated tests

```
cd backend      && mvnw.cmd verify                       :: unit + integration tests (Docker must run)
cd mobile-app   && flutter analyze && flutter test
cd admin-panel  && npx ng test --watch=false && npx ng build
```

| Component | Tests | What they cover |
|---|---|---|
| Backend | 125 | Every API flow against real throwaway PostgreSQL/PostGIS, Valkey and MinIO containers (Testcontainers): sign-in, profiles, photos, discovery rules, matching races, chat, live events, blocks, reports, privacy, deletion, Premium webhooks, admin roles, database constraints |
| Mobile app | 56 | Sign-in, onboarding, light and dark mode, discovery, swiping, Super Likes, likes with comments, Undo, prompts, profile tips, likes, matches, chat, typing indicator, reactions, photos, voice, "Are you sure?", date sharing, settings, hiding from contacts, safety actions, push registration and notification taps |
| Admin panel | 14 | Sign-in, role-based navigation, the token interceptor, moderation pages, plan prices and features, flagged accounts |

Backend tests never touch your local `docker compose` database. They start their own containers.

---

## 10. Known limitations and next steps

**Not built yet, or needing your accounts:**
- **Premium checkout in the app:** the backend creates Razorpay orders and verifies webhooks, but the app has no payment screen yet. It also needs Razorpay keys.
- **SMS:** no provider is connected (for example MSG91 or Twilio). Phone codes are only printed in the backend log.
- **Push on iOS and the web:** needs Apple setup (APNs) and Firebase web configuration.
- **Terms of Service and Privacy Policy:** sign-up asks people to accept them, but the documents don't exist yet.
- **Branding:** the app name, logo and app icon are still placeholders.

**Technical limits to know about:**
- **Not built yet:** app languages (Tamil, Hindi) and video calls (needs a paid calling service such as Agora or LiveKit).
- **Undo, Boost and extra Super Likes** work for Premium accounts, but Premium can't be bought until the payment screen exists.
- **"Are you sure?"** uses a word list (`backend/src/main/resources/moderation/offensive-words.txt`). It can't understand context, so it only warns and never blocks. Add words to that file as needed.
- **Hide from contacts** matches only accounts whose phone number is verified, and needs the person to tap "Update from my contacts" after adding new contacts.
- **Live chat runs on one backend instance.** Running several instances needs a shared message broker (for example RabbitMQ).
- **Voice message length is reported by the app,** because the server doesn't decode audio.
- **Voice recording isn't available in browsers:** browsers record WebM, which the server doesn't accept.
- **The app uses Firebase's older `getToken` API,** which firebase_messaging 17 marks as deprecated, because the backend is verified with registration tokens. See `core/push/push_messaging.dart`.
- **Locally, the backend uses MinIO's admin login.** Production should use a restricted storage key.

**To go live** (so people can use it outside your Wi-Fi):
1. Host the backend, PostgreSQL + PostGIS, Valkey and S3-compatible storage on a server or cloud provider.
2. Get a domain with HTTPS, and set `API_BASE_URL=https://...` for release builds.
3. Use real secrets, a real SMTP service, and an SMS provider. Remove `OTP_DEV_FIXED_CODE` and set `OTP_SMS_MOCK_ENABLED=false`.
4. Add Razorpay keys and build the checkout screen.
5. Publish Terms and Privacy documents, choose the branding, and sign release builds for the Play Store and App Store.

---

## 11. More documentation

- [documentation/ARCHITECTURE.md](documentation/ARCHITECTURE.md): module design, security, and how each phase works internally
- [documentation/DATABASE.md](documentation/DATABASE.md): tables, constraints and migrations
- [documentation/API.md](documentation/API.md): every endpoint. The live, always-current version is at http://localhost:8080/swagger-ui.html
- [CLAUDE.md](CLAUDE.md): working rules for this project
