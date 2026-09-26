# FitLink — Maintenance & Debugging Guide

Written 2026-09-07 for the developer who owns this system and needs to diagnose
production bugs without re-reading 500 Java files.

**Scope note.** The request that produced this document asked for a feature map
starting with *"create patient / view patient / update patient / delete patient"*.
There are no patients here. The equivalent record — the thing users create, read,
update and delete all day — is a **Booking**, with **Client profile** as the
long-lived person record. §2 documents those. Everything else is this codebase,
not a template.

**How this relates to the other docs.** [HANDOFF.md](HANDOFF.md) is the project
log: what was built, what is open, why decisions went the way they did. This file
is the operating manual: how to find a bug. When they disagree, HANDOFF.md §0 is
newer on *status*; this file is newer on *mechanism*.

---

## 1. Architecture

### The two repos

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend`. Spring Boot 3.4.1, Java 21, Maven. 504 Java files. |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend`. React 18 + TypeScript + Vite + Tailwind. 220 files. |
| **Same GitHub repo** | `abdelrahman-eldeeb/fitlink` — two branches, not two repositories. |

They are one product: a fitness marketplace (client / coach / gym manager /
admin), Alexandria-only, EGP.

### Frontend structure

```
src/
  main.tsx            entry
  router/index.tsx    every route, every errorElement
  pages/              auth/ client/ coach/ gym/ admin/ qr/   — one file per screen
  api/                37 modules, one per domain. NONE of them calls fetch()
  api/client.ts       the ONLY place fetch() lives. Auth header, 401 handling, ApiError
  context/            AuthContext, LanguageContext, NotificationsContext, ThemeContext
  components/         shared UI (Button, ErrorModal, ProtectedRoute, ...)
  layouts/            ClientLayout, CoachLayout, GymLayout, AdminLayout
  locales/            en / ar (admin screens are English-only, deliberately)
```

The rule that matters: **a screen never calls `fetch`.** It calls
`somethingApi.method()` in `src/api/`, which calls `api.get/post/patch/put/delete`
in `src/api/client.ts`. One file knows about HTTP. When you are tracing a request,
you always land in `src/api/client.ts:request()`.

### Backend structure

Package-per-feature, and each feature package has the same four layers:

```
com.example.fitlink.<feature>/
  controller/   @RestController — HTTP in, DTO out. No business logic.
  service/      the rules. <X>Service (interface) + <X>ServiceImpl.  @Transactional lives here.
  repository/   Spring Data JPA interfaces.
  model/        JPA entities + enums.
  dto/          request/response records.
```

Roughly 30 such packages: `auth`, `booking`, `payment`, `gym`, `user`, `qr`,
`nutrition`, `workout`, `schedule`, `health`, `admin`, `appeal`, `waitlist`, …
Cross-cutting concerns live in `common/`:

| Path | What |
|---|---|
| `common/exception/GlobalExceptionHandler.java` | **every** HTTP error status in the app is decided here |
| `common/config/SecurityConfig.java` | filter chain, public endpoints, CORS |
| `common/config/ProductionSafetyCheck.java` | refuses to boot on unsafe prod config |
| `common/config/ConfigPresenceCheck.java` | refuses to boot on missing required keys |
| `common/config/SentryConfig.java` | error-monitor scrubbing |
| `common/web/CorrelationIdFilter.java` | `X-Request-Id` → MDC → every log line |
| `common/audit/AuditLog.java` | the `fitlink.audit` structured log |
| `common/idempotency/` | `Idempotency-Key` header handling |
| `auth/web/` | `TokenAuthenticationFilter`, `RoleGuard`, `RolePolicy`, `OwnershipGuard` |

### Database

Postgres. **84 tables.** No Flyway, no Liquibase — `spring.jpa.hibernate.ddl-auto=validate`,
schema applied by **hand-run SQL** from `src/main/resources/db/`. A fresh database
gets `baseline_2026_09_26.sql` alone; the `phase_*.sql` files are history.

Local: port **5434**, database `deeebb`, user `postgres`. Integration tests use a
second throwaway database `fitlink_it` on the same server.

Column-level reference: [SCHEMA.md](SCHEMA.md).

### Authentication

**Opaque 256-bit bearer tokens, stored only as SHA-256 in `auth_sessions`.**
Server-side sessions, not JWTs — deliberately, because this app suspends accounts
and a token that cannot be revoked makes suspension theatre.

Three layers run on every `/api/**` request, in this order:

1. **`TokenAuthenticationFilter`** (servlet filter) — reads `Authorization: Bearer …`,
   looks up the session, puts an `AuthenticatedUser` in the SecurityContext.
   Clears the context in a `finally` because Tomcat reuses threads.
2. **`RoleGuard` + `RolePolicy`** (interceptor) — *may an account of this kind call
   this endpoint at all?* One ordered table of 300-odd rules, first match wins.
   **Fails closed**: no matching rule = refused. Answers **403**.
3. **`OwnershipGuard`** (interceptor) — *is this record yours?* Pins every owner id
   and record id in the path to the session. Answers **404, not 403**, so ids
   cannot be probed by walking numbers.

**This is the single most useful debugging fact in the codebase:**

> **403 = RoleGuard. 404 = OwnershipGuard.** They fail differently on purpose.

Frontend side: token in `localStorage` under `fitlink_session_token`, attached by
`src/api/client.ts`. Any 401 anywhere calls `onUnauthorized()` and clears the
session app-wide. On boot the app calls `/api/auth/me` rather than trusting the
cached user object — because anyone with devtools can edit localStorage.

CSRF is disabled and that is correct: header auth + `STATELESS`, no cookie to
ride. **Revisit in the same commit if auth ever moves to cookies.**

### External services

The honest table:

| Service | State |
|---|---|
| **Google Sign-In** | Real. `GoogleTokenVerifier` verifies ID tokens against Google's keys. |
| **Sentry** | Dependency present, config present, **effectively wired to nothing** — see §5. |
| **Payments (Paymob)** | **Simulated.** `PaymentProvider` is a seam; a mock is the only implementation. No money has ever moved. |
| **File storage (R2)** | **Does not exist.** `StorageProvider` is a seam. Certificates arrive as base64 `data:` URLs into a TEXT column. |
| **Email / SMS** | **Seams only.** `EmailProvider`, `SmsProvider` have no implementation. This is why password reset cannot complete. |
| **Strava** | Real OAuth + activity import (`fitness/` package). Fitbit/Garmin were removed — leftover config keys still exist. |
| **Google Calendar** | Simulated — the booking stores an event id the client supplies. |

Rule enforced by `ProviderSeamTest`: **nothing outside `com.example.fitlink.provider`
may name a concrete provider.**

### Deployment

There is **no Dockerfile, no fly.toml, no docker-compose, no deploy script in
this repo.** Deployment is Railway (backend) + a static host (frontend), driven
from `application-prod.properties` and platform environment variables. CI is
three GitHub Actions workflows that build and test; **none of them deploys.**

Environment variables production requires (from `application-prod.properties`
and the two boot checks):

```
SPRING_PROFILES_ACTIVE=prod
TZ=Africa/Cairo                              # or the app refuses to boot
DATABASE_URL / DATABASE_USERNAME / DATABASE_PASSWORD
FITLINK_QR_SIGNING_KEY                       # >= 32 chars
FITLINK_SECURITY_CORS_ALLOWED_ORIGINS        # exact https origin, no '*'
FITLINK_FRONTEND_BASE_URL / FITLINK_BACKEND_BASE_URL
SENTRY_DSN                                   # optional — warns, does not block
```

### How data flows

```
┌─────────────────────────────────────────────────────────────────────────┐
│ BROWSER                                                                 │
│                                                                         │
│  pages/client/ConfirmBooking.tsx        ← a screen. Never calls fetch.   │
│         │ bookingsApi.createBooking(req, idempotencyKey)                │
│         ▼                                                               │
│  src/api/bookings.ts                    ← names the URL                 │
│         │ api.postIdempotent('/api/bookings', key, req)                 │
│         ▼                                                               │
│  src/api/client.ts  request()           ← THE ONLY fetch() in the app   │
│         • adds  Authorization: Bearer <localStorage token>              │
│         • 401 → clear session app-wide, throw ApiError(401)             │
│         • !ok  → throw ApiError(status, body.message)                   │
└─────────┬───────────────────────────────────────────────────────────────┘
          │  HTTPS   POST /api/bookings
          ▼
┌─────────────────────────────────────────────────────────────────────────┐
│ SPRING BOOT                                                             │
│                                                                         │
│  CorrelationIdFilter        X-Request-Id → MDC → every log line         │
│  RequestSizeLimitFilter     10 MB cap                                   │
│  CORS / HTTPS               SecurityConfig                              │
│  TokenAuthenticationFilter  bearer token → AuthenticatedUser            │
│  SecurityConfig rules       401 if unauthenticated & not PUBLIC         │
│  IdempotencyFilter          replay a stored response for a repeat key   │
│  ─────────────── DispatcherServlet ───────────────                      │
│  RoleGuard      (RolePolicy)   ── refuses 403 ──▶                       │
│  OwnershipGuard (SessionOwnership) ── refuses 404 ──▶                   │
│         ▼                                                               │
│  BookingController         @Valid @RequestBody → 400 on a bad body      │
│         ▼                                                               │
│  BookingServiceImpl        @Transactional. ALL the rules. Throws        │
│         │                  ConflictException / BadRequestException /    │
│         │                  ResourceNotFoundException                    │
│         ▼                                                               │
│  Repositories (JPA)  ──▶  PostgreSQL  (80 tables, checks + FKs + partial │
│         │                              unique indexes do the last mile) │
│         ▼                                                               │
│  EarningsCreditService / PaymentServiceImpl  → credit_balance, payments │
│         ▼                                                               │
│  ┌── on the way out ────────────────────────────────────────────────┐   │
│  │ GlobalExceptionHandler  — the ONLY place a status code is chosen │   │
│  │   ResourceNotFound→404  Conflict→409  BadRequest→400             │   │
│  │   MethodArgumentNotValid→400  TooManyRequests→429                │   │
│  │   ServiceUnavailable→503  Exception→500 (+ log.error, no detail) │   │
│  └──────────────────────────────────────────────────────────────────┘   │
└─────────┬───────────────────────────────────────────────────────────────┘
          │
          ▼
   EXTERNAL:  Google (real) · Strava (real) · Paymob (mock) · R2 (absent)
              Email/SMS (absent) · Sentry (present but see §5)
```

---

## 2. Feature map

The five the request asked for, mapped onto this domain.

### 2.1 Login

| | |
|---|---|
| **Screen** | `src/pages/auth/Login.tsx` |
| **API module** | `src/api/auth.ts` → `authApi.loginWithPassword` |
| **Endpoint** | `POST /api/auth/login/password` (**public** — in `PUBLIC_ENDPOINTS`) |
| **Controller** | `user/controller/AuthController.java:121` |
| **Service** | `user/service/AuthServiceImpl.loginWithPassword` → `auth/service/SessionIssuer.issue` |
| **Tables** | `users` (read), `auth_sessions` (insert) |

Business rules:
- Wrong email and wrong password return the **same** message, deliberately. Do not
  try to make the error more specific.
- Failure is a **409 Conflict**, not a 401. `src/api/auth.ts` documents this.
- Email lookup is `LOWER(TRIM(...))` on both sides since `phase_ak`.
- Rate limited per email **and** per IP (`LoginRateLimiter`). Only a
  `ConflictException` counts as a failed attempt — so a broken dependency cannot
  lock everyone out.
- Both outcomes are audited: `auth.login.succeeded` (userId) /
  `auth.login.failed` (email + ip).
- Token lifetime: 30 days idle, **90 days absolute**, swept daily by
  `AuthSessionSweeper`.

Failure points:
- **"Incorrect email or password" with a correct password** → per HANDOFF §5.2,
  five dev users (16, 17, 18, 28, 31) had their hashes destroyed and now have the
  password `TestPass!234`. That includes both everyday accounts. It is the
  password, not the code.
- 429 → rate limiter. It is in-memory and per-instance; a restart forgets it.
- Google sign-in needs a **second** call (`/api/auth/google/session`) to get a
  token. Forgetting it produces a user with no session.

### 2.2 Create — a Booking

| | |
|---|---|
| **Screens** | `pages/client/BookSlot.tsx` → `ConfirmBooking.tsx` → `Pay.tsx` |
| **API** | `src/api/bookings.ts` → `bookingsApi.createBooking(req, idempotencyKey)` |
| **Endpoint** | `POST /api/bookings` — sends an **`Idempotency-Key`** header |
| **Controller** | `booking/controller/BookingController.java:38` |
| **Service** | `booking/service/BookingServiceImpl.createBooking` (line 72) |
| **Tables** | `bookings`, `availability_slots`, `client_profiles`, `client_packages`, `client_memberships`, `payments`, `platform_account`, `promo_code_redemptions` |

Business rules that actually reject bookings (all `409 Conflict`):
- The **slot must be locked before it is counted** —
  `availabilitySlotRepository.findByIdForUpdate` at line 97, then capacity check.
  A path that skips the lock can double-book.
- Same for the client: `clientProfileRepository.findByIdForUpdate` at line 83,
  which is what makes credit spending and duplicate-purchase checks safe.
- One client cannot book the same slot twice — enforced by a **partial unique
  index**: `uq_bookings_slot_client ON (availability_slot_id, client_profile_id)
  WHERE status <> 'CANCELLED'`. Cancelling frees the seat.
- Payment method is exclusive: credit / package / membership cannot be combined.
- Membership rules: must belong to this client, not expired, valid with this
  coach, in-person only.
- The **client does not set the price** (that was a real exploit, fixed in §6u).
- The whole charge is parked in `platform_account` escrow and only released on a
  **QR scan** (`QrSettlementService`).

Failure points:
- A double-tapped Buy button is safe *only* because of the idempotency key. It is
  generated in the screen, at the start of the attempt — a retry that invents a
  new key defeats it.
- `Booking`'s slot field is **`availabilitySlot`**, not `slot`.
- `bookings` has 7 CHECK constraints. An enum value the Java side accepts but the
  CHECK does not becomes a 500, not a 400.

### 2.3 View — a Booking / a Client

| | |
|---|---|
| **Screens** | `pages/client/MyBookings.tsx`, `pages/coach/MyBookings.tsx`, `pages/coach/ClientDetail.tsx` |
| **Endpoints** | `GET /api/bookings/{bookingId}`, `GET /api/bookings/client/{clientProfileId}`, `GET /api/bookings/coach/{coachProfileId}`, `GET /api/clients/{clientProfileId}`, `GET /api/clients/search` |
| **Controllers** | `BookingController`, `user/controller/ClientController` |
| **Tables** | `bookings` + joins to `client_profiles`, `coach_profiles`, `availability_slots`, `users` |

Business rules:
- `GET /api/clients/search` has **no id in the path**, so OwnershipGuard has
  nothing to check. It is restricted purely by `RolePolicy` to COACH and
  GYM_MANAGER. That rule is the only thing stopping one client browsing the whole
  client directory.
- `/api/bookings/coach/{coachProfileId}` **is an ownership-checked path even
  though it does not start `/api/coaches`.** Any path carrying a
  `coachProfileId` belongs to that coach.

Failure points:
- **`LEFT JOIN` is load-bearing in the ownership queries.** An unassigned coach,
  an independent coach with no gym, or a class with no named coach turns an inner
  join into zero rows — *even for the record's own client*. Empty list where data
  clearly exists: suspect this first.
- **There is no pagination anywhere.** A coach with 2000 bookings loads all of
  them (HANDOFF §0.2a 11).

### 2.4 Update — Client profile

| | |
|---|---|
| **Screen** | `pages/client/EditProfile.tsx` |
| **API** | `src/api/users.ts` |
| **Endpoints** | `PATCH /api/users/{userId}/profile`, `PATCH /api/users/{userId}/client-profile`, `PUT /api/users/{userId}/client-profile/fitness-goals` |
| **Controller** | `user/controller/UserController.java` |
| **Service** | `user/service/UserServiceImpl` |
| **Tables** | `users`, `client_profiles`, `client_fitness_goals` (join) |

Business rules:
- The two PATCHes return **204 No Content**. `src/api/client.ts` short-circuits
  204 and returns `undefined` — a caller that expects an object back gets
  `undefined`, not an error.
- `PUT …/fitness-goals` is a **replace**, not a merge. Sending a partial list
  deletes the rest.
- `RolePolicy` pins `PUT /api/users/*/client-profile/fitness-goals` to CLIENT
  only, while `/api/users/**` is otherwise `ANY`.
- Media/URL fields are validated in JPA `@PrePersist`/`@PreUpdate` hooks
  (`StoredUrlPolicy`, `StoredDocumentPolicy`) on five entities. **A new media
  column has to be added to its entity's hook by hand.**

Failure points:
- Data "disappearing after an update" on this screen is almost always the
  replace-semantics of the fitness-goals PUT.
- A validation failure inside `@PreUpdate` surfaces at **flush time**, which is at
  the end of the transaction — the stack trace points at the commit, not at the
  setter.

### 2.5 Delete — cancelling a Booking

There is **no hard delete of a booking anywhere.** Status moves to `CANCELLED`.

| | |
|---|---|
| **Screen** | `pages/client/MyBookings.tsx` (client), `pages/coach/MyBookings.tsx` (coach) |
| **Endpoints** | `PATCH /api/bookings/{id}/cancel`, `PATCH /api/bookings/{id}/coach-cancel` |
| **Service** | `BookingServiceImpl.cancelBooking` (426), `coachCancelBooking` (466) |
| **Tables** | `bookings`, `availability_slots`, `payments`, `penalty_charges`, `platform_account`, `client_profiles.credit_balance` |

Business rules:
- Only `CONFIRMED` bookings can be cancelled, and **not after the session has
  started**. Both are 409.
- Cancelling flips the partial unique index off, which frees the seat.
- Refunds of HELD money come out of **platform escrow, not off the coach**.
  `reverseSplit` is shared by all three refund paths.
- Penalty is **asymmetric** by design: a late client cancellation charges a
  penalty; a coach cancellation compensates the client.

Failure points:
- A `DELETE` verb where the API wants `PATCH` now returns **405**, not 500.
- The genuinely destructive delete in the system is
  `DELETE /api/coaches/{id}/availability/{slotId}` — that one really removes a row.

---

## 3. Database

### The tables that matter

Of 80, these are the ones you will actually read during an incident:

| Group | Tables |
|---|---|
| **Identity** | `users`, `client_profiles`, `coach_profiles`, `gyms`, `auth_sessions`, `oauth_accounts` |
| **Money** | `payments`, `platform_account`, `penalty_charges`, `promo_codes`, `promo_code_redemptions` |
| **The core transaction** | `bookings`, `availability_slots`, `class_schedules`, `class_registrations` |
| **Entitlements** | `client_packages`, `coach_packages`, `client_memberships`, `membership_tiers` |
| **QR** | `qr_credentials`, `qr_scan_events` |
| **Ops** | `idempotency_keys`, `provider_events`, `notifications` |

### Relationships, in words

```
users ──1:1──▶ client_profiles ──┐
      ──1:1──▶ coach_profiles ───┤
      ──1:1──▶ gyms              │
                                 │
coach_profiles ──1:N──▶ availability_slots ──1:N──▶ bookings ◀──N:1── client_profiles
coach_profiles ──N:1──▶ gyms  (affiliatedGym — nullable; independent coaches have none)
bookings ──N:1──▶ client_packages / client_memberships  (both nullable)
bookings ──1:N──▶ payments ──▶ credit_balance on coach_profiles / gyms / client_profiles
bookings ──1:1──▶ session_notes
coach_ratings ──▶ EITHER booking_id OR class_registration_id   (always null-check!)
```

Three of these nullable relationships are the reason `LEFT JOIN` is mandatory in
the ownership queries.

### Required fields, constraints, foreign keys

- Every table has `id bigint NOT NULL` primary key and most have
  `created_at timestamp DEFAULT now() NOT NULL`.
- **82 foreign-key indexes** were added in `phase_aq` (2026-09-03). Before that,
  half the FKs had no index — deletes and joins scanned.
- **277 indexes / 702 columns / 80 tables** is the current shape. If a restored
  baseline does not match those counts, the restore is wrong.
- **Enums are CHECK constraints, not Postgres enum types.** `bookings` alone has
  7. Adding a Java enum value without a matching `ALTER TABLE … DROP CONSTRAINT …
  ADD CONSTRAINT` produces a 500 at insert time.
- **Partial unique indexes** carry two rules the code depends on:
  - `uq_bookings_slot_client … WHERE status <> 'CANCELLED'`
  - one ACTIVE QR credential per membership
- **`char(n)` is `bpchar` in Postgres and fails Hibernate's `varchar` validation.**
  Always `varchar(n)`.

### Common database errors, and what they look like

| Error | Reaches the client as | Cause |
|---|---|---|
| `ConstraintViolationException` (unique) | **500** `INTERNAL_ERROR` | double insert that the code did not pre-check. Idempotency and webhook dedup catch theirs deliberately, *outside* the transaction |
| CHECK violation | **500** | a Java enum value the CHECK does not list |
| FK violation | **500** | referenced row deleted, or ids crossed between environments |
| `SchemaManagementException` at boot | **app will not start** | an entity does not match the applied schema — a migration was not run |
| `UnexpectedRollbackException` | **500**, nowhere near the cause | a constraint violation was caught *inside* its own transaction. See §9 |

**A missing record** is the well-behaved case: services throw
`ResourceNotFoundException` → **404** with a real message. If the id was in the
*path*, `OwnershipGuard` will usually have already returned a **bare 404 with no
body** before the service ran — that is how you tell the two apart.

**Invalid data submitted** now has three distinct answers, and they were only
separated recently:
- unparseable JSON or a wrong field type → **400**, "The request body could not be read…"
- fails `@Valid` bean validation → **400**, naming the offending fields
- parses and validates, but breaks a rule → **409** with the rule's own message

---

## 4. Error handling

### Frontend

Two mechanisms, and neither reports anywhere.

1. **`src/api/client.ts`** is the funnel. It throws `ApiError { status, message, body }`
   for every non-2xx. Notice what it handles that a naive client would not:
   - a **401** calls the app-wide `onUnauthorized()` before throwing, so every
     screen finds out at once
   - a **204** returns `undefined` rather than parsing an empty body
   - a **non-JSON** body (Spring's CORS string, the Vite proxy's HTML error page
     when the backend is dead) falls back to `Request failed with status N`
     instead of blowing up in `JSON.parse`

2. **Screens** catch it and set local state:
   ```ts
   catch (err) {
     setError(err instanceof ApiError ? err.message : t('auth.login.failed'))
   }
   ```
   rendered by `<ErrorBanner>` (inline) or `<ErrorModal>` (blocking, with a
   "way out" button — only 4 screens use it).

3. **`RouteError`** in `src/pages/RouteFallback.tsx` is wired as `errorElement` on
   every top-level route. It catches render-time throws and shows a role-aware
   "go home". There is **no React `ErrorBoundary` class component** — the router's
   `errorElement` is the whole safety net, so a throw inside a portal or an event
   handler still reaches the console unstyled.

> **Known gap: 91 sites do `.catch(() => {})`.** Most are background loads where
> that is correct. Some are not — clearing a notification in `NotificationBell`
> swallows its own failure, so the row stays and the user is told nothing. When
> a user reports "I clicked it and nothing happened", check for a swallowed catch
> before anything else.

### Backend

**`common/exception/GlobalExceptionHandler.java` decides every error status in
the application.** No controller has a try/catch. Read that one file and you know
the whole error contract.

| Thrown | Status | Code |
|---|---|---|
| `ResourceNotFoundException` | 404 | `NOT_FOUND` |
| `NoResourceFoundException` (unmapped URL) | 404 | `NOT_FOUND` |
| `HttpRequestMethodNotSupportedException` | 405 | `METHOD_NOT_ALLOWED` |
| `ConflictException` | 409 | `CONFLICT` |
| `TooManyRequestsException` | 429 | `TOO_MANY_REQUESTS` |
| `ServiceUnavailableException` | 503 | `SERVICE_UNAVAILABLE` |
| `BadRequestException` | 400 | `BAD_REQUEST` |
| `MethodArgumentNotValidException` (`@Valid`) | 400 | `BAD_REQUEST` + field names |
| `HttpMessageNotReadableException` | 400 | `BAD_REQUEST` |
| `IllegalArgumentException` | 400 | `BAD_REQUEST` |
| **anything else** | **500** | `INTERNAL_ERROR`, message **not** leaked, `log.error` on the server |

Statuses decided *before* the handler ever runs:

| Status | Decided by |
|---|---|
| **401** | `SecurityConfig` — no/expired token on a non-public endpoint |
| **403** | `RoleGuard` — wrong *kind* of account |
| **404 with an empty body** | `OwnershipGuard` — not your record |
| **413** | `RequestSizeLimitFilter` — over 10 MB |
| **replayed 2xx** | `IdempotencyFilter` — a repeated `Idempotency-Key` |

Response shape, matched by the frontend:
```json
{ "status": 409, "error": "CONFLICT", "message": "You're already booked into this session.", "timestamp": "…" }
```
In production `server.error.include-message=never` and `include-stacktrace=never`
are pinned, so nothing leaks *around* this handler either.

### Where errors are logged

- **Console only.** There is no `logback-spring.xml` and no file appender. On
  Railway that means the platform's stdout capture, with the platform's retention.
- Every line carries the correlation id:
  `logging.pattern.level=%5p [${spring.application.name:},%X{correlationId:-}]`
- `AuditLog` writes structured `key=value` on a dedicated **`fitlink.audit`**
  logger so a deployment can route it somewhere durable separately. It redacts by
  key *and* by value shape (a 40+ char token-alphabet run, a `data:` URL).
- **The audit trail is log lines, not rows** — no table, no tamper-evidence.
- There is no HTTP access log. A 4xx that never throws leaves **no trace at all**.

### When the database is unavailable

Nothing handles it specially. Hikari fails to hand out a connection, the JPA call
throws, `handleUnexpected` catches it, logs the full stack trace and returns a
generic **500 "Something went wrong."** The frontend shows a generic message. There
is no health-check endpoint exposed, no circuit breaker, and no alert. **You find
out from a user.** Closing that is the single highest-value operational fix
available (see §5).

---

## 5. Sentry — read this section before trusting a Sentry dashboard

Sentry is **backend-only**, and as currently wired it will almost certainly report
**nothing**. Both claims were verified against the actual resolved jars, not from
memory.

### What exists

| | |
|---|---|
| Dependency | `io.sentry:sentry-spring-boot-starter-jakarta:7.18.0` (`pom.xml:104`) |
| Configuration | `common/config/SentryConfig.java` — a `Sentry.OptionsConfiguration` |
| Properties | `application.properties:103` and `application-prod.properties:117` |
| DSN | `sentry.dsn=${SENTRY_DSN:}` — **empty by default**, so Sentry is off locally and in tests. That default is correct. |
| Scrubbing | `beforeSend` removes `Authorization`, cookies, **the entire request body**, and any query param whose name looks sensitive. Tagged with `correlationId`. `sendDefaultPii=false`. |
| Test | `SentryScrubbingTest` covers the scrubbing predicate only. |

The scrubbing is genuinely well done. The wiring is not.

### Problem 1 — the exception resolver never runs

Spring collects every `HandlerExceptionResolver` bean and sorts them by order.

- `HandlerExceptionResolverComposite` (the one that runs `@RestControllerAdvice`)
  is registered by `WebMvcConfigurationSupport` with **order 0**.
  *(Verified: `iconst_0` → `HandlerExceptionResolverComposite.setOrder` in
  spring-webmvc 6.2.1, the resolved version.)*
- `SentryExceptionResolver` is registered with `SentryProperties.exceptionResolverOrder`,
  which defaults to **1**. Sentry's own javadoc: this order "determines whether
  all web exceptions are reported, or only uncaught exceptions."

The composite runs first. `GlobalExceptionHandler` has
**`@ExceptionHandler(Exception.class)`**, so it handles *everything* and returns a
non-null `ModelAndView`. The chain stops. **Sentry's resolver is never invoked —
not even for a 500.**

### Problem 2 — there is no logging integration either

`log.error("Unhandled exception", ex)` in `handleUnexpected` would normally reach
Sentry through the `sentry-logback` appender. That artifact is **not on the
classpath** — the dependency tree is only:

```
io.sentry:sentry-spring-boot-starter-jakarta
  └─ io.sentry:sentry-spring-boot-jakarta
       ├─ io.sentry:sentry
       └─ io.sentry:sentry-spring-jakarta
```

No `sentry-logback`. So the second route is closed too.

### Problem 3 — no release marker, no frontend SDK

- `sentry.release` is set nowhere. `useGitCommitIdAsRelease` defaults to true but
  needs a `git.properties` that this build does not produce, so **every event
  would land under "no release"** and "which deploy broke this" is unanswerable.
- The frontend has **no Sentry package at all** (`@sentry/react` is not in
  `package.json`). A React crash, a failed fetch, a swallowed `.catch(() => {})` —
  none of it is reported anywhere. HANDOFF §6l lists the release marker and the
  alerts as "still to do, in the Sentry UI"; the two problems above are in code.

### What to fix, in order (each is small)

```properties
# 1. Report handled 500s too — put Sentry's resolver ahead of the advice.
sentry.exception-resolver-order=-2147483648
```
That alone makes it report *every* exception including the routine 4xx ones,
which `SentryConfig`'s own javadoc says it does not want. So do it the other way:

```xml
<!-- 1 (better). Report what handleUnexpected already logs, and only that. -->
<dependency>
  <groupId>io.sentry</groupId>
  <artifactId>sentry-logback</artifactId>
  <version>7.18.0</version>
</dependency>
```
```properties
sentry.logging.minimum-event-level=error
sentry.release=${RAILWAY_GIT_COMMIT_SHA:${SENTRY_RELEASE:unknown}}
```
`handleUnexpected` is the only place that calls `log.error` on an unhandled
exception, so the logback appender reports exactly the 500s and nothing else —
which is precisely the design `SentryConfig` describes. **Verify the fix by
throwing a deliberate exception from a scratch endpoint and confirming the event
arrives; do not assume it.**

3. Add `@sentry/react` to the frontend with `tracesSampleRate: 0` and an
   `ErrorBoundary` around the router.

### How to read a Sentry issue (once it works)

- **Stack trace** — read **bottom-up**. The deepest frame is where it threw; the
  first frame in `com.example.fitlink.*` is *your* code and is where to start. Frames
  in `org.springframework.*` or `org.hibernate.*` above it are plumbing.
- **Failing file and line** — the topmost `com.example.fitlink` frame gives
  `BookingServiceImpl.java:97`. That maps directly to a file in this repo.
- **Breadcrumbs** — the chronological trail before the error: SQL statements
  (Hibernate), log lines, HTTP calls. The last 3–5 are the useful ones. Note that
  **request bodies are scrubbed to null**, so breadcrumbs will not show you the
  payload — reproduce locally instead.
- **Request inspection** — you get method, URL, headers minus `Authorization`
  and cookies. The **`correlationId` tag** is the bridge: copy it, grep the
  platform logs for it, and you have every log line from that one request.
- **Release** — currently absent (see above). After fixing, the release is the
  git SHA and `git log <sha>` tells you what shipped.
- **Frontend vs backend vs DB vs external:**

  | Signal | Layer |
  |---|---|
  | stack frames are `.tsx`/`.ts` | frontend (needs `@sentry/react` first) |
  | top frame in `com.example.fitlink.*.service` | backend logic |
  | `org.hibernate` / `org.postgresql` / `HikariPool` in the trace | database |
  | `java.net` / `HttpClient` / a provider class | external service |
  | `ConstraintViolationException` | database rejected the write |
  | `UnexpectedRollbackException` | a caught constraint violation — see §9 |

- **Reproducing locally:**
  1. Copy the request method + path from the event.
  2. Start a second backend so you do not disturb yours:
     `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`
  3. Sign in as the same *role* (the user id is in the audit log, not the event —
     PII is off).
  4. Replay with `curl` against 8081, passing your own bearer token.
  5. If the trace shows a repository method, run its SQL against `deeebb` directly.

---

## 6. Common bugs

| Symptom | Likely causes | Where to investigate | Check first | Typical fix |
|---|---|---|---|---|
| **400** with field names | `@Valid` rejected the body | the DTO record in `<feature>/dto/` | which field the message names | fix the frontend payload, or relax the annotation if the rule is wrong |
| **400** "body could not be read" | malformed JSON, or wrong type for a field | DevTools → Network → Request payload | a number sent as a string, a `null` in a primitive | correct the type in `src/api/<module>.ts` |
| **401** on every call after working fine | session expired (30d idle / 90d absolute), revoked by suspension, or password change | `auth_sessions` row for that user | `SELECT * FROM auth_sessions WHERE user_id = ?` | sign in again. If it recurs immediately, check `users.status` |
| **401** where you expected 403 | endpoint is not in `PUBLIC_ENDPOINTS` (or, for a GET, `PUBLIC_READS`) and no token was sent — including a signed-out screen calling an endpoint that was only ever given a role rule | `src/api/client.ts` — was `authToken` set? | is `localStorage.fitlink_session_token` present | usually AuthContext boot order |
| **403 for everybody, including admin** | **`RoleGuard`** — no rule matches, and it fails closed | `auth/web/RolePolicy.java` | a single `*` does **not** match a deeper path | add a rule. **Never add a bypass** |
| **403 for one role only** | the rule names the wrong party | `RolePolicy` + `frontend-call-surface.json` | `jq '.[] \| select(.path=="…")' src/test/resources/frontend-call-surface.json` | correct the rule's role set |
| **404 with an empty body** | **`OwnershipGuard`** — the record is not yours | `auth/web/OwnershipGuard.java` | any path var carrying `coachProfileId` belongs to the coach | add the route to the right id set, or fix the caller |
| **404 with a message** | the service threw `ResourceNotFoundException` | the service method | does the row exist in `deeebb`? | data problem, not a code problem |
| **404 on an endpoint you just wrote** | **the backend has not restarted.** There is no devtools | your terminal | did you restart? | restart. Unmapped URLs return 404 now, so a 500 no longer means "route missing" |
| **405** | right path, wrong verb | `src/api/<module>.ts` | `patch` vs `put` vs `post` | fix the verb |
| **409** | a business rule refused | the `throw new ConflictException` with that message — grep it | the message is written for humans and says exactly which rule | usually correct behaviour; only a bug if the rule is wrong |
| **429** | `LoginRateLimiter` / `QrRateLimiter` / `RateLimiter` | in-memory, per instance | restart clears it | wait, or restart in dev |
| **500** | anything unhandled | the server log — `handleUnexpected` logs the full trace | grep the log for the correlation id from `X-Request-Id` | depends. A constraint violation is the most common |
| **503** | a provider seam with no implementation | `ServiceUnavailableException` | password reset, email, SMS, file storage | expected until those are wired |
| **Empty list where data exists** | **inner join dropped the row** (unassigned coach, independent coach with no gym, class with no coach) | the `@Query` in the repository | is it `LEFT JOIN`? | change to `LEFT JOIN` |
| **Empty list, second cause** | ownership query returned nothing because the *relationship* is missing | `SessionOwnership` | does the coach have `affiliatedGym` set? | data, or a widened rule |
| **Failed DB write, silent** | a `.catch(() => {})` on the frontend | `grep -n "catch(() => {})" src/pages/<screen>` | 91 such sites exist | surface the error on the sites where it matters |
| **Data disappears after an update** | a PUT with **replace** semantics sent a partial list | `PUT …/fitness-goals` and similar | did the caller send the full list? | send the full list, or change the endpoint to PATCH |
| **Double booking / double charge** | a code path that skipped `findByIdForUpdate` | `BookingServiceImpl:83` and `:97` | is the row locked before it is counted? | lock first. The DB partial unique index is the backstop |
| **Slow request** | no pagination; N+1 (mostly batched in §6z but not universally); a missing index | the SQL in the log at `show-sql` | how many rows is it returning? | pagination is the real fix and is not built |
| **Production-only bug** | **timezone.** `TZ` unset ⇒ container runs UTC ⇒ every "now" is 2–3h off | `ProductionSafetyCheck` refuses to boot on this now | did the app boot at all? | set `TZ=Africa/Cairo` |
| **Production-only, second cause** | prod profile settings — HTTPS redirect loop, CORS | `application-prod.properties` | `require-https` **and** `forward-headers-strategy` must be set together | set both |
| **"Refusing to start"** | `ProductionSafetyCheck` or `ConfigPresenceCheck` doing their job | the printed list — it names each problem | read the list | fix the config. **Never delete the check** |
| **Missing env var** | see the §1 deployment list | boot log | `FITLINK_QR_SIGNING_KEY` must be ≥32 chars | set it |
| **External API failure** | Google/Strava only — everything else is a mock | the provider class | is the token expired? Strava refreshes lazily | usually re-auth |
| **Frontend crash / white screen** | a render throw outside the router's `errorElement` | browser console | the real stack is only in the console — nothing reports it | fix, then add `@sentry/react` so you find out next time |

---

## 7. Debugging workflow

**1. Reproduce.** Get: the role, the exact screen, the action, and the time.
Reproduce in your own browser as an account of the same *role* first — most
"cannot reproduce" here is a role/ownership difference, not a data difference.

**2. Browser DevTools — Console.** Uncaught React errors, i18n key warnings, and
CORS refusals appear here and nowhere else. Nothing is reported off-device.

**3. DevTools — Network.** This is the highest-yield step in this codebase.
- Find the failing call. Note the **status code** — §6's table is indexed by it.
- **Copy the `X-Request-Id` response header.** Every response has one.
- Check the request headers: is `Authorization: Bearer …` present?
- Check the response body: a JSON `{status, error, message}` is your own backend
  talking. Anything else (HTML, a bare string) means the request never reached a
  controller — proxy, CORS, or the backend is down.

**4. Backend logs.** Grep for the correlation id you just copied:
```bash
grep '<the X-Request-Id value>' <log>
```
Every line of that one request comes back together, including the `fitlink.audit`
entries. This is what the correlation id was built for. If nothing matches, the
request never reached the app.

**5. Sentry.** **Read §5 first.** Until the wiring is fixed, an empty Sentry is not
evidence of anything. After it is fixed: find the event, note the release, read
the stack bottom-up, and use the `correlationId` tag to jump back to step 4.

**6. Trace the code.** Do not grep first — the knowledge graph is faster:
```bash
graphify query "where is booking cancellation handled" \
  --graph /Users/deeebb/IdeaProjects/fitlink/graphify-out/merged-graph.json
```
For "who calls this endpoint, and as what role?", the call-surface snapshot beats
grep outright:
```bash
jq -r '.[] | select(.path | test("bookings")) | "\(.role) \(.method) \(.path)  <- \(.screen)"' \
   src/test/resources/frontend-call-surface.json
```
Then follow the layers: `src/pages/…` → `src/api/…` → `<feature>/controller` →
`<feature>/service/…Impl` → `<feature>/repository`.

**7. Root cause.** Ask, in this order:
1. Which layer refused? (status code → §4's table → the exact class)
2. Is it authorization? 403 = `RolePolicy`, 404-empty = `OwnershipGuard`. Stop here
   if so; it is a one-line fix in one of two files.
3. Is it validation? 400 → the DTO's annotations.
4. Is it a business rule? 409 → grep the message string; it is unique.
5. Is it data? Query `deeebb` directly and confirm the row exists and its
   relationships are populated.
6. Only then suspect the logic.

**8. Fix safely.**
```bash
git checkout -b fix/<short-name>          # never work on backend/frontend directly
```
- Change the **narrowest** layer that can be correct. A 403 is fixed in
  `RolePolicy`, not by widening a guard.
- If it needs a schema change, write a new `phase_*.sql` — never edit an old one,
  never edit the baseline except by hand-patching it and re-verifying (§2 of HANDOFF).
- Restart the backend. There is no hot reload.

**9. Test.**
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw test           # 386 unit, ~10s, no DB
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -Pit verify    # + 61 integration, needs fitlink_it
cd /Users/deeebb/fitlink--frontend && npx tsc --noEmit          # the frontend's only check
```
If you changed which endpoints a screen calls, regenerate the call surface or CI
will fail:
```bash
cd /Users/deeebb/fitlink--frontend && npm run call-surface
```
Then **push `backend` before `frontend`** — the frontend job checks against a
snapshot that lives in the backend repo.

---

## 8. Critical files

Ranked. Read them in this order.

**1. `src/main/java/com/example/fitlink/common/exception/GlobalExceptionHandler.java`** (~180 lines)
Every error status in the application. **Read this first — it is the smallest file
with the largest explanatory power.** Breaks if: a new exception type has no
handler and falls to the 500 catch-all. Careful with: the `Exception.class`
handler — it is what stops Sentry seeing anything (§5), and removing it would
leak internals instead.

**2. `src/api/client.ts`** (frontend, ~160 lines)
The only `fetch()` in the app. Auth header, 401 cascade, 204 handling, non-JSON
fallback, `ApiError`. Breaks if: you add a header or change error shape — every
screen's catch block assumes `ApiError`. Careful with: the 401 branch. Making it
conditional would leave dead sessions in the UI.

**3. `auth/web/RolePolicy.java`** (358 lines)
One ordered table, first match wins, covering all ~319 endpoints. Fails closed.
Breaks if: you add an endpoint without a rule (403 for everyone) or use a single
`*` where the path is deeper. Careful with: **order**. Moving a family default
above a specific rule silently widens access. `RolePolicyCoverageTest` catches a
*missing* rule; nothing catches a *wrong* one.

**4. `auth/web/OwnershipGuard.java`** (521 lines)
Pins every owner id and record id in a path to the session; answers 404. Breaks
if: a path variable is spelled differently (`registrationId` vs `classRegId` vs
`classRegistrationId` all exist) and the new spelling is in no set — the endpoint
becomes unprotected while looking protected. Careful with: **do not widen a set to
make a 404 go away** without confirming the caller genuinely owns the record.

**5. `booking/service/BookingServiceImpl.java`** (673 lines)
The core write path, and the most rule-dense file in the system. Breaks if: a new
path skips `findByIdForUpdate` on the slot or the client. Careful with: the lock
ordering and the `@Transactional` boundaries.

**6. `common/config/SecurityConfig.java`**
The filter chain, `PUBLIC_ENDPOINTS`, CORS, HTTPS. Careful with: `PUBLIC_ENDPOINTS`
— every entry is an endpoint anyone on the internet can call. The list is 9 items
and each has a comment explaining why.

**7. `common/config/ProductionSafetyCheck.java`**
Refuses to boot on unsafe production config. Careful with: **never disable it to
get a deploy through.** It has caught the HTTPS redirect loop and the UTC
timezone, both of which look like broken deploys.

**8. `auth/service/AuthSessionService.java`**
Session lifetime, `authenticate()` re-reading status and role on every request.
Careful with: the TTL values (`30`/`90` days) exist only as inline `@Value`
defaults — an operator reading the properties files cannot see them.

**9. `src/context/AuthContext.tsx`** (frontend)
Owns the token, the cached user, boot restore, the 401 handler and
`logoutEverywhere`. Careful with: the boot sequence — it calls `/api/auth/me`
rather than trusting localStorage, and that is a security property, not a
performance choice.

**10. `src/main/resources/db/baseline_2026_09_26.sql`**
The whole schema, and the only thing CI's integration job loads. Careful with:
it must keep up with the `phase_*` files, or CI validates the entities against a
stale schema. It is a straight `pg_dump` of `fitlink_it` (command in its
header), cut under a new date and pointed at from `.github/workflows/build.yml`.
The previous file was hand-patched to dodge Postgres 18's CHECK-constraint
re-spelling and fell five migrations behind; review a re-dump by diffing the
restored schema against the source with the CHECK spelling normalised.

**11. `src/main/resources/application-prod.properties`**
Every production policy decision in one file, each with a comment. No secrets.

---

## 9. AI coding safety

### Never modify casually

| File | Why |
|---|---|
| `RolePolicy.java` / `OwnershipGuard.java` | one wrong line is an authorization hole with no visible symptom |
| `SecurityConfig.java` | `PUBLIC_ENDPOINTS` and the GET-only `PUBLIC_READS` are the internet's entry list; `PublicCatalogueIT` pins the edges of the second |
| `ProductionSafetyCheck.java` / `ConfigPresenceCheck.java` | they exist to fail loudly; disabling them converts a loud failure into a silent one |
| `baseline_2026_09_26.sql` and applied `phase_*.sql` | the baseline is a dump — re-dump under a new date, don't hand-edit; phase files are history. Add a new file instead |
| `SentryConfig.java` `beforeSend` | removing a scrub ships a live bearer token to a third party. **Irreversible** |
| `GlobalExceptionHandler` `handleUnexpected` | it deliberately does not leak `ex.getMessage()` |
| `EarningsCreditService` / `PaymentServiceImpl.record*` | "paid" and "credited" must not drift |

### Requires a database migration

- adding/removing/renaming a field on any `@Entity`
- adding a value to any enum that is stored as a string (**the CHECK constraint
  must be altered too** — this is the most common way a change passes tests and
  fails in production)
- any new index

`ddl-auto=validate` means Hibernate **will refuse to start** if the entity and the
schema disagree. That is your safety net: a missed migration is a boot failure,
not silent corruption. Write a new `phase_<letter>.sql`, apply to `deeebb` **and**
`fitlink_it`, hand-patch the baseline, re-verify.

### Can break authentication

- anything in `auth/` — especially `AuthSessionService.authenticate` and
  `TokenAuthenticationFilter`'s `finally` block (removing the context clear leaks
  one user's identity to the next request on that thread)
- `SecurityConfig`'s matcher order — `/api/auth/admin/**` must stay, or any signed-in
  user could mint an admin
- `AuthContext.tsx` boot order
- moving auth to cookies **without re-enabling CSRF in the same commit**

### Can break existing data

- a `PUT` endpoint whose semantics are replace-not-merge
- widening or narrowing a CHECK constraint on a table with rows
- `TRUNCATE` anywhere — the integration suite truncates 80 tables and **refuses to
  run against any database not named `fitlink_it`** for exactly this reason
- the escrow/refund paths — `reverseSplit` is shared by all three

### Requires testing before you trust it

Anything touching money, QR settlement, booking creation, or concurrency:
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -Pit verify
```
Note the coverage shape honestly: **all 38 test classes are auth, money, QR or
concurrency.** 23 packages — `nutrition`, `rating`, `workout`, `gym`, `pkg`,
`schedule` and more — have **no test of any kind**, and the frontend has **zero
tests**, only a compile. A green build tells you the money paths still work. It
tells you nothing about the diet planner.

### Safe for AI to do automatically

- adding a screen that only reads existing endpoints
- i18n keys in `src/locales/` (client/coach/gym screens; admin is English-only)
- Tailwind/styling changes
- adding a `@Query` that is a `LEFT JOIN` read
- adding a test
- comments and documentation
- adding a `RolePolicy` rule for a **new** endpoint (not editing an existing one)

### Four Spring traps that will cost you an afternoon

1. **`@Transactional` on a self-invoked method is a no-op.** Spring applies it by
   proxy; a method calling its own annotated method runs with no transaction at
   all. This is why `IdempotencyStore`, `WebhookEventStore` and `QrSettlementService`
   are separate beans rather than tidier methods.
2. **A constraint violation cannot be caught inside its own transaction.** It is
   already marked rollback-only, so returning normally fails the commit with
   `UnexpectedRollbackException` — an error nowhere near its cause. Throw, and
   catch outside.
3. **Entities loaded in one transaction are detached in the next.** A
   `readOnly = true` verify step hands the next step dead lazy proxies. Re-load by
   id inside the transaction that mutates.
4. **`@ConditionalOnMissingBean` only works in an `@AutoConfiguration`.** On a
   scanned `@Component` the bean silently does not exist.

---

## 10. Learning priority

Ranked for *this* system, by how often each will be the thing standing between you
and a fixed bug. You are not trying to become a full-time engineer; stop when the
next item stops paying.

**1 — The status-code map.** §4's two tables. 403 = RoleGuard, 404-empty =
OwnershipGuard, 409 = a business rule, 500 = unhandled. This alone routes 80% of
bug reports to the right file in under a minute.

**2 — DevTools Network + the `X-Request-Id` header.** Status code, request headers,
response body, correlation id. Four things, one panel, and it separates "the
frontend sent something wrong" from "the backend refused" from "the request never
arrived."

**3 — The four-layer path.** `pages/ → api/ → controller → serviceImpl → repository`.
Once this is automatic, you can find any feature's code in three file opens.

**4 — Reading a stack trace bottom-up**, and finding the first
`com.example.fitlink` frame. Useful the moment a 500 appears, and a prerequisite
for Sentry being worth anything.

**5 — Fixing the Sentry wiring** (§5). Currently you learn about production errors
from users. This is a few lines of config and one dependency, and it is the
highest-leverage thing on this list that is not knowledge.

**6 — `RolePolicy` and `OwnershipGuard`.** Not the whole files — the *shape*: an
ordered rule table where first match wins and no match means refused, and a set of
path-variable names pinned to the session. Every authorization bug lives in one of
these two ideas.

**7 — SQL against `deeebb`.** `SELECT` and `JOIN`, nothing more. "Does the row
actually exist, and are its foreign keys populated?" resolves a surprising share of
"the app is broken" reports as "the data is missing."

**8 — The migration discipline.** Entity change ⇒ new `phase_*.sql` ⇒ apply to both
databases ⇒ hand-patch the baseline. `ddl-auto=validate` will catch you if you
forget, which is why this is 8th and not 2nd.

**9 — Transactions and locking.** `@Transactional`, why self-invocation defeats it,
and why `findByIdForUpdate` must come before a count. Only needed when you touch
booking, payment or QR — but *essential* there, because the failures are races and
races do not reproduce.

**10 — The provider seams.** `payment` / `storage` / `email` / `sms`. Not needed to
fix bugs; needed the day you wire Paymob or R2. Read
[PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md) then.

### Three things to do this week, before any of the above

1. **Fix the Sentry wiring** (§5). You currently have no production error visibility.
2. **Expose a health endpoint and alert on it.** Database-unavailable is
   indistinguishable from any other 500 today.
3. **Decide where logs go.** Console-only with platform retention means an incident
   older than the retention window is unexaminable, and the audit trail goes with it.
