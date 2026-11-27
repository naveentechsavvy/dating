# Project guide for Claude

Full-stack dating application, built phase by phase. Read [README.md](README.md),
[documentation/ARCHITECTURE.md](documentation/ARCHITECTURE.md) and
[documentation/DATABASE.md](documentation/DATABASE.md) before starting work.

## Phase status

| Phase | Scope | Status |
|---|---|---|
| 1 | Workspace inspection, architecture, schema, plan | ✅ Done |
| 2 | Project setup: backend, Flutter, Angular, Docker, Flyway | ✅ Done and reviewed |
| 3 | Auth (register, mock OTP, login, JWT + refresh, logout, forgot password), profiles, photos (MinIO), preferences, interests, location | ✅ Done, awaiting review |
| 4 | Swipes, mutual matches, compatibility with reasons, daily recommendations, likes, explore | ✅ Done, awaiting review |
| 5 | Real-time chat (STOMP), icebreakers, voice messages, notifications (FCM) | ✅ Done, awaiting review |
| 6 | Selfie verification, privacy, block and report, deactivate/delete/export, premium (no fake payments), date suggestions | ✅ Done, awaiting review |
| 7 | Angular admin: login, dashboard, users, verifications, reports, content, plans, audit log, RBAC | ✅ Done, awaiting review |
| 8 | Hardening, full tests, build verification, docs | ✅ Done, awaiting review |
| 9 | Engagement and safety: swipe gestures, prompts, likes with comments, Super Likes, Undo, Boost, activity status, photos in chat, "are you sure?" warning, share date plan, hide from contacts, flagged accounts, "Marriage" goal, profile tips, dark mode, typing indicator, message reactions | ✅ Done, awaiting review |

Work on **one phase at a time**. At the end of each phase, report: files changed, test and build results, and remaining issues. Then **wait for the user's approval** before starting the next phase.

## Rules from the user

- Package `com.datingapp`. Flutter uses **Riverpod** (not GetX), go_router and Dio.
- PostgreSQL + PostGIS, with Flyway migrations only. Never edit an applied migration; add `V<n>__*.sql`.
- Secrets live only in `infrastructure/.env` (git-ignored). Commit only `.env.example`. Never hardcode credentials.
- Don't invent an app name or branding. Use the generic "Dating App" and "Admin Panel".
- No fake functionality: no buttons that do nothing, no simulated payment success, and no claim that a plain selfie proves liveness.
- Enforce block, match and privacy rules on the backend, not just in the UI.
- Keep logic out of controllers (controller → service → repository, DTOs at the boundary).
- Add no unnecessary dependencies. Build and test every component before reporting.
- Don't modify anything outside this folder. Commit only when the user asks.

## Environment (Windows)

- Java 21, Maven wrapper (`backend/mvnw.cmd`), Flutter 3.44, Node 24. Use the Angular CLI through `npx ng` (Angular 22; the global CLI 19 doesn't support Node 24).
- Docker Desktop must be running. Services: `cd infrastructure && docker compose up -d`.
- Android emulator id: `Medium_Phone_API_36.1`. Its backend URL is `http://10.0.2.2:8080`.
- MinIO uses Chainguard's image pinned by digest, because official MinIO images are no longer published.

## Commands

- Backend: `./mvnw verify` (Testcontainers) · run: `./mvnw spring-boot:run` (reads `../infrastructure/.env`)
- Mobile: `flutter analyze && flutter test` · `flutter build apk --debug`
- Admin: `npx ng test --watch=false && npx ng build` · run: `npx ng serve` (proxies `/api` to `:8080`)
