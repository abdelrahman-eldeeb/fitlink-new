# FitLink — Project Architecture

Written 2026-09-18 by the Lead Agent at the start of the production-readiness audit.
Discovery only: nothing in the code was changed to produce this. Backend head `8e8af1b`,
frontend head `a6972fa`. For history and verification detail, `HANDOFF.md` is the long
record; this file is the map.

Companion deliverable: [PRODUCTION_READINESS_REPORT.md](PRODUCTION_READINESS_REPORT.md).

---

## 1. Shape of the system

```
 Phone browser (mobile web app, 430px shell, en/ar, light/dark)
        │  HTTPS, Authorization: Bearer <opaque session token>
        ▼
 React 18 SPA  ──/api──►  Spring Boot 3.4.1 monolith (Java 21)  ──JDBC──►  PostgreSQL
 (Vite, Tailwind)          one deployable, 35 domain packages            80 tables, hand-run SQL
                           11 scheduled jobs (DB-locked, one instance)
                                    │
                                    ├── Strava OAuth (the only live third party)
                                    ├── Google Sign-In (ID-token verification)
                                    ├── Sentry (optional, DSN by env)
                                    └── Provider seams with NO vendor: Payment (mock),
                                        Email / SMS (unconfigured), Storage (in-memory)
```

| | Backend | Frontend |
|---|---|---|
| Path | `/Users/deeebb/IdeaProjects/fitlink` | `/Users/deeebb/fitlink--frontend` |
| Branch | `backend` | `frontend` (same GitHub repo `abdelrahman-eldeeb/fitlink`) |
| Stack | Spring Boot 3.4.1, Java 21, Maven, JPA/Hibernate 6, Spring Security, Lombok, OpenPDF, zxing, google-api-client, Sentry | React 18, TypeScript 5, Vite 5, Tailwind 3, react-router 6, react-i18next, lucide-react, jsQR, Photo Sphere Viewer |
| Size | 509 main Java files (~41k lines), 74 test files | 92 page files, 61 components (~38k lines of TS/TSX) |

Push order when both change: **backend first**, because the frontend's CI checks its call
surface against a snapshot that lives on the backend branch.

---

## 2. Roles

| Role | Enum | Signs up at | Home |
|---|---|---|---|
| Client | `CLIENT` | `/register/client` | `/client/home` |
| Coach | `COACH` | `/register/coach` | `/coach/home` |
| Gym | `GYM_MANAGER` | `/register/gym` | `/gym/home` |
| FitLink team | `ADMIN` | created by another admin (`/admin/create-admin`) | `/admin/dashboard` |

Coaches and gyms carry an `ApprovalStatus`; approval is an admin action
(`AdminApprovalController`).

---

## 3. Backend

### 3.1 Packages (`com.example.fitlink.*`)

| Area | Packages |
|---|---|
| Identity & access | `auth`, `user`, `common.config` (SecurityConfig, ProductionSafetyCheck, ConfigPresenceCheck) |
| Marketplace catalogue | `gym`, `specialty`, `sessiontype`, `certification`, `portfolio`, `platform` (hero slides) |
| Scheduling & booking | `workinghours`, `booking` (slots, bookings), `schedule` (gym classes), `waitlist`, `reschedule` |
| Selling | `pkg` (coach packages, client packages), `membership` (tiers, client memberships), `promo`, `referral` |
| Money | `payment` (payments, escrow, earnings credit, financial ledger, payout events), `token` (FitLink Tokens: wallet, lots, ledger, store, card purchase, refund routing — phase_bu), `penalty`, `admin` (disputes/refunds), `appeal`, `reporting` (earnings, revenue, PDFs, admin metrics) |
| QR | `qr` (credentials, verification, settlement, admin payouts, rate limiter, sweeper) |
| Coaching | `workout`, `nutrition` (diet plans, grocery lists, templates), `health` (metrics, notes, annotations), `inquiry` (coach introductions), `messaging` (coach ↔ client conversations per package purchase — phase_bv) |
| Loyalty & trust | `loyalty`, `rating`, `classissue` (problem reports), `invitation` (gym→coach) |
| Integrations | `fitness` (Strava OAuth, My Runs), `provider` (payment/email/sms/storage seams) |
| Cross-cutting | `common.*` — exceptions, idempotency filter, audit log, notifications, token cipher, scheduler lock, validation policies |

### 3.2 HTTP surface

58 controllers, **330 endpoint mappings**. Every endpoint needs a rule in `auth/web/RolePolicy`
(deny by default). Full per-endpoint table: `SECURITY_ENDPOINT_AUDIT.md`; role × resource
matrix: `AUTHORIZATION_MATRIX.md`. The frontend's reachable calls (~407 rows) are frozen in
`src/test/resources/frontend-call-surface.json` and checked by `FrontendCallSurfaceTest`.

Main base paths: `/api/auth`, `/api/users`, `/api/coaches/{coachProfileId}/…`,
`/api/gyms/{gymId}/…`, `/api/clients/{clientProfileId}/…`, `/api/bookings`, `/api/payments`,
`/api/qr/…`, `/api/admin/…`, `/api/waitlist`, `/api/fitness`, `/api/hero-slides`.

### 3.3 Request pipeline

1. `CorrelationIdFilter` — request id into MDC and the response.
2. `TokenAuthenticationFilter` — bearer token → `auth_sessions` row (stored hashed) → `AuthenticatedUser`.
3. `RoleGuard` + `RolePolicy` — role rule per (method, path); fails closed (403). **Admins short-circuit it.**
4. `OwnershipGuard` — path ids (`clientProfileId`, `coachProfileId`, `gymId`, `userId`, booking/package/membership/dispute ids) must belong to or be related to the caller (404 on failure). **It never reads request bodies** — an endpoint whose owner/resource id is only in the body is outside it.
5. `IdempotencyFilter` — `Idempotency-Key` on the purchase endpoints (`idempotency_keys`).
6. Controllers → services (`@Transactional`) → Spring Data repositories.
7. `GlobalExceptionHandler` — 400 validation / 404 / 409 / 429 / 503 with a JSON `ErrorResponse`.

### 3.4 Background jobs (all `@Scheduled`, each guarded by `SchedulerLock` so one instance runs it)

| Job | Every | Does |
|---|---|---|
| `BookingAutoCompletionScheduler` | 5 min | completes past bookings |
| `ClassAttendanceAutoCompletionScheduler` | 5 min | completes past class registrations |
| `BookingReminderScheduler` | 10 min | session reminders (in-app notification rows) |
| `WaitlistExpiryScheduler` | 5 min | expires waitlist offers, passes to the next |
| `SuspensionExpiryScheduler` | 5 min | lifts timed suspensions |
| `SlotGenerationScheduler` | 24 h | generates slots from working hours |
| `AuthSessionSweeper` | 24 h | removes expired sessions (90-day cap) |
| `QrCredentialSweeper` | 24 h | purges QR credentials after 7 days |
| `OAuthStateSweeper` | 6 h | purges stale OAuth states |

### 3.5 Key domain mechanics

- **Booking** — `availability_slots` (capacity `max_clients`, `is_booked` = derived "full"),
  `bookings` (status, payment method, price set by the server since §6u). Seat safety relies on
  `AvailabilitySlotRepository.findByIdForUpdate`; duplicate-purchase safety on
  `ClientProfileRepository.findByIdForUpdate` (row locks, not constraints).
- **Money** — every party has a signed credit balance (client, coach, gym, platform/admin).
  A client pays by **card or FitLink Tokens** only (phase_bu, 2026-09-25): cash and paying from
  My Credit were removed — refused by the server, not just hidden. Either way the purchase is a
  `payments` row (memberships: the membership row) **held** in admin credit until an admin sends
  it (`QrPayoutService`). Refunds of HELD money come out of escrow (`reverseSplit`), then
  `ClientRefunds` puts them back the way they were paid: Tokens for a Token purchase, EGP
  My Credit for card. Earnings count only credited money. No platform commission.
- **Tokens** — `token_wallets` (balance, row-locked), `token_lots` (value locked at purchase),
  append-only `token_transactions` + `token_lot_movements`. Cost = EGP price rounded **up**,
  oldest lots first (`TokenWalletService`). Bought gateway-first (`TokenPurchaseService`:
  PENDING until webhook/verify, then one PENDING→PAID claim); with the mock gateway only when
  `fitlink.payments.allow-simulated=true` (dev; prod refuses to boot with it on). Payment method
  never changes the entitlement: `TokenCheckout` runs after the ordinary purchase path.
- **Card payments are not real yet.** `PaymentProvider` is `MockPaymentProvider`; the card
  screen calls `createBooking` with method VISA and the server records it. Token purchases alone
  go through the provider (and are refused in prod until a real one exists). See the readiness report.
- **QR** — opaque signed token (`FITLINK_QR_SIGNING_KEY`), stored as a hash, encoded as the text
  `FITLINK:REDEEM:v1:<token>` (never a URL). Session/class codes live until the session ends;
  package/membership passes rotate every 30 s and are bound to the issuing `auth_session`.
  Redeemed only via `POST /api/qr/verify` by COACH/GYM_MANAGER, single use (`@Version` + claim),
  relationship-checked, rate-limited in memory (10 invalid scans / 10 min locks a scanner).
  A successful scan awards points and makes held money sendable.
- **Penalties** — late cancellation, coach cancellation (historical: refused cash); a signed ledger
  (`penalty_charges`) with appeals.
- **Loyalty** — points ledger on the client, perks with stock, awarded on scan.
- **Package messaging** (phase_bv, 2026-09-26) — `package_conversations` (one per purchase and
  coach) and append-only `package_messages`. Participants are the conversation's client and
  coach, read from the session (OwnershipGuard `conversationId` + the service; everyone else
  404). Writable only while the package is live (`PackageMessagingService.closedReason`);
  history stays readable. Each message notifies the other person through `NotificationService`
  in the same transaction, with `ref_type=CONVERSATION` so the bell opens that thread.
  Per-sender limit 20/min, 300/h (`MessageRateLimiter`, in-memory).
- **Live push** — `common/realtime/LiveEventHub` + `GET /api/events/stream` (server-sent events,
  bearer header, read with fetch). Package messages arrive the instant they commit; every
  notification nudges the bell. Published after commit, streams closed on session revocation,
  10-min lifetime, 25 s heartbeat. In-memory, so per instance — a second instance needs a shared
  channel. Apps re-sync on reconnect and keep a slow poll as fallback.

### 3.6 Configuration and secrets

| File | Committed | Holds |
|---|---|---|
| `application.properties` | yes | dev defaults (DB `localhost:5434/deeebb`), `fitlink.time-zone` default Africa/Cairo |
| `application-prod.properties` | yes | policy only; every secret is `${ENV_VAR:}` |
| `application-local.properties` | **no** (gitignored) | local secrets; optional import |
| `application-it.properties` | yes (test) | points at `fitlink_it` |

`ProductionSafetyCheck` refuses to boot the `prod` profile with: exposed reset tokens,
role guard in report mode, HTTPS off / forwarded headers unset, dev CORS origins, empty or `*`
or non-https CORS origins, `ddl-auto` other than validate, stack traces on, missing/short QR
signing key, timezone unset or disagreeing with the JVM. It does **not** check the payment,
email, SMS or storage providers.

---

## 4. Database

- PostgreSQL (local 18, Postgres.app on port 5434). **80 tables**, 78 JPA entities,
  `ddl-auto=validate`.
- **No migration tool.** Schema is hand-run SQL in `src/main/resources/db/`: a fresh database
  gets `baseline_2026_09_26.sql` (a `pg_dump` carrying every migration through `phase_bs`); the
  `phase_*.sql` files are history. `phase_ar`/`phase_as`/`phase_at` are data/structure updates
  an existing non-local database would need. Column reference: `SCHEMA.md`.
- 277 indexes including 82 foreign-key indexes (`phase_aq`). Unique constraints carry some
  invariants (lower(email), booking slot, one payment per booking); others are row locks.
- Databases: `deeebb` (dev, real test data), `fitlink_it` (integration suite; truncated per test,
  guarded by name).
- Tables that grow without a sweeper: `idempotency_keys`, `provider_events`, `notifications`,
  `qr_scan_events` (swept: `auth_sessions`, `oauth_states`, `qr_credentials`).

---

## 5. Frontend

- Entry `src/main.tsx` → `App.tsx` → contexts (`AuthContext`, `LanguageContext`,
  `ThemeContext`, `NotificationsContext`) → `src/router/index.tsx`.
- **102 route entries**: 8 signed-out (welcome, login, forgot/reset, 3 sign-ups), 27 client,
  18 coach, 18 gym, 20 admin, plus fallbacks. Every screen except the entry ones is lazy-loaded.
  Four layouts with role guards (`ProtectedRoute`); admin is English-only.
- API layer: `src/api/*.ts` (38 modules) over one `fetch` wrapper `src/api/client.ts` — bearer
  token in `localStorage` (`fitlink_session_token`), central 401 → sign out, `ApiError`,
  `postIdempotent` for purchases. **No request timeout or retry.**
- i18n: `src/locales/{en,ar}`, RTL by `dir`; `scripts/check-i18n.mjs`. Theme tokens in
  `src/index.css` (light + dark). Design rules: `design-system/fitlink/MASTER.md`, `UX_RULES.md`.
- Shared UX pieces: `TopHeader` + `BackButton` (`parentOf` fallback), `Dialog`,
  `useUnsavedChangesGuard`, `ErrorBanner`, `Spinner`, `QrPassCard`, `CardPaymentScreen`.
- Health & Steps: `src/lib/health/` with Apple Health / Health Connect adapters behind one
  interface; native plugins in `native/health/` are **written but have never run** (no Capacitor).
- No maps library is installed (discovery is list-based; see the requirements matrix).

---

## 6. Integrations

| Integration | State |
|---|---|
| Payments (Paymob intended) | **Seam only.** `MockPaymentProvider`; signed webhook proven against the mock (`PaymentWebhookIT`). No money has ever moved. `PAYMENT_INTEGRATION_READINESS.md`. |
| Email | `UnconfiguredEmailProvider` — nothing sends; password reset cannot complete. |
| SMS / push | `UnconfiguredSmsProvider`; no push. Notifications are in-app rows only. |
| File storage (R2 intended) | `InMemoryStorageProvider`. Certificates/ID/photos are client-supplied data URLs / links; 360 tours blocked. |
| Maps | Google Maps **links** only (gym `googleMapsUrl`); no embedded map. |
| Strava | Live OAuth, tokens encrypted with `TokenCipher`, My Runs UI. |
| Google Sign-In | ID-token verification (`GoogleAuthServiceImpl`). |
| Apple Health / Health Connect | Frontend + native code prepared, never executed; data stays on the device. |
| Sentry | Wired, PII scrubbing tested; DSN by env, off when unset. |
| Analytics | None. |

---

## 7. Infrastructure and operations

| Concern | What exists |
|---|---|
| Hosting | **Nothing is deployed.** The intended target is documented (Railway backend, Neon Postgres, Cloudflare Pages frontend — `SECURITY_ARCHITECTURE.md` §5) but no Dockerfile, platform config or IaC is in either repo. |
| CI | GitHub Actions: backend `build.yml` (unit + integration on Postgres 18); frontend `build.yml` (`tsc && vite build`) and `call-surface.yml`. Green on the current heads. |
| CD / rollback | None. |
| Migrations in deploy | Manual psql; no tool, no versions table. |
| Health checks | No actuator, no health/readiness endpoint. |
| Logging | Logback with correlation id in the pattern; audit events on logger `fitlink.audit` (log lines, not a table). |
| Error tracking | Sentry (optional). |
| Metrics / alerts | None. |
| Backups | Would be the host's (Neon PITR); never rehearsed. |
| Rate limiting | In-memory, per instance (login, QR). |
| Time | Africa/Cairo pinned; prod refuses to boot if `TZ`/`fitlink.time-zone` disagree. |

---

## 8. Tests

| Suite | Count | Runs |
|---|---|---|
| Backend unit (Surefire) | ~461 | `./mvnw test`, no DB |
| Backend integration (Failsafe, `*IT`) | ~142 | `./mvnw -Pit verify` against `fitlink_it` |
| Frontend | 28 (Node test runner; health adapters + navigation fallbacks) | `npm test` |
| Frontend build | `tsc` + `vite build` | CI |
| E2E / browser | **none** | — |

What the backend tests concentrate on: authorization (role policy, ownership, call surface),
money conservation and escrow concurrency, QR (payload, lifetime, device binding, concurrency,
in-app-only redemption, payouts), idempotency, webhook, validation, catalogue reads, schedulers'
lock. Thin or absent: most **business rules** (cancellation windows and fees, reschedule limit,
waitlist timing, reminders, coach strikes, loyalty amounts, referrals, rating eligibility,
report→suspension, approval gating, class cancellation cutoff, tier deletion) and any rendered UI.
Details in the readiness report.

---

## 9. Where to look

| Question | Start |
|---|---|
| Anything | `graphify query "<q>" --graph graphify-out/merged-graph.json` |
| Current state / how to run | `HANDOFF.md` §0.00 |
| Security design / verified vs modelled | `SECURITY_ARCHITECTURE.md`, `SECURITY_REVIEW.md` |
| Who may call what | `AUTHORIZATION_MATRIX.md`, `SECURITY_ENDPOINT_AUDIT.md` |
| QR | `SECURITY-QR.md` |
| Files / media | `FILE_SECURITY.md` |
| Payments go-live | `PAYMENT_INTEGRATION_READINESS.md` |
| Schema | `SCHEMA.md` |
| Operating it | `MAINTENANCE.md` |
