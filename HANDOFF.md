# FitLink — Handoff

Rewritten **2026-08-25**, updated **2026-08-30**. Everything described here is
committed and pushed; both repos are clean. Purpose: let a fresh session get
productive without re-deriving the codebase. Supersedes the 2026-08-02 version.

**If you have been asked to finish the security brief, read §0 first** — it is
the remaining work with the reasoning behind it, and it is the only section
written for that job.

> **Read this first, then `graphify query "<your question>"`.** The knowledge
> graph is faster than grep for "where does X live". See §9.

---

## 0. If you are here to finish the security brief — start here

A 54-section security-hardening brief was worked through in order. **Phases 1
through 7 are done, committed and pushed.** This section is the remaining work,
written so you do not have to re-derive the decisions behind it. Everything
below §1 is background; you need §1 (build/run) and §4 (gotchas) and can read
the rest as required.

### Where it stands

| Phase | State |
|---|---|
| 1 — critical vulnerabilities | Done (§6b–§6f), including one not on the brief's list |
| 2 — authorization architecture | Done (§6g) |
| 3 — production blockers | Done (§6h) |
| 4 — money | Done (§6i) **except §19 idempotency** |
| 5 — QR | Done (§6j) |
| 6 — files, tour, SSRF | Done (§6k) except malware scanning, which needs R2 |
| 7 — observability | Done (§6l) |
| **8 — provider abstractions** | **Not started** |

309 backend tests, 0 failures. Five of the brief's six documents exist:
`SECURITY_ARCHITECTURE.md`, `SECURITY_ENDPOINT_AUDIT.md`,
`AUTHORIZATION_MATRIX.md`, `FILE_SECURITY.md`, plus `SECURITY-QR.md`.
`SECURITY_REVIEW.md` and `PAYMENT_INTEGRATION_READINESS.md` belong to Phase 8.

### The three things left, in the order they should be done

**A. An integration test suite — do this first, and here is why.**

Every one of the 309 tests is a unit test over mocks. Three phases of
concurrency correctness now rest on database primitives that **nothing which
runs ever touches**:

| Primitive | Protects | Added in |
|---|---|---|
| `PaymentRepository.claimForRelease` (conditional UPDATE) | Escrow released once | §6i |
| `findBy…ForUpdate` (`PESSIMISTIC_WRITE`) | Concurrent refunds | §6i |
| `QrCredential.@Version` | One scan settles | §6j |
| `lockSingleton()` | Platform balance | pre-existing |
| Unique booking-slot constraint | Double-booking | pre-existing |

Each is *modelled* in its test — a compare-and-set, a mutex — which proves the
service is correct **given** the primitive and nothing about the primitive.
Phase 4 found two real double-payment bugs; the fixes are unverified end to
end. Adding Phase 8 on top of that widens the same gap.

The suite deliberately has no database (`FitlinkApplicationTests` is a
placeholder). **§0.1 has the concrete setup, the four tests, and the trap that
makes such tests pass for the wrong reason.**

**B. §19 idempotency — deferred from Phase 4 on purpose.**

Release is already idempotent (`claimForRelease`), penalty payoff is idempotent
and tested, and refunds are capped. **What does not exist** is a key mechanism
for purchase, booking creation, class registration, membership/package purchase
and — the one that matters — the payment webhook.

It was deferred because the webhook handler is its main consumer. **That was
over-cautious — see §0.1**, which supersedes this: the key store and the replay
wrapper are provider-agnostic, they close a bug that exists today, and only the
webhook's event-id extraction actually waits for the adapter.

Shape: an `idempotency_keys` table (key, endpoint, request hash, response body,
status, created_at), a new `phase_am_*.sql` migration, and a wrapper that
returns the stored response on a repeat. **Note the schema convention** —
migrations are hand-run SQL, and a *fresh* database now takes
`db/baseline_2026_08_30.sql` alone rather than replaying the `phase_*` chain
(§2). Add a new `phase_am` file for existing databases and re-cut the baseline.

**C. Phase 8 — provider abstractions.**

Four interfaces so business logic never imports a vendor SDK:

| Interface | For | Notes |
|---|---|---|
| `PaymentProvider` | Paymob | `createPayment`, `verifyPayment`, `refundPayment`, `processWebhook`. **Do not touch the internal money model** — it is the domain layer and Phase 4 verified its invariants. Paymob sits underneath it as an adapter. |
| `StorageProvider` | Cloudflare R2 | Target architecture already designed in [FILE_SECURITY.md](FILE_SECURITY.md) §4 — read it rather than redesigning. |
| `EmailProvider` | unchosen | Its first consumer is `PasswordResetDelivery`, which is why password reset is still unavailable in production (§6d). |
| `SmsProvider` | unchosen | No consumer yet. |

**Do not implement Paymob, email or SMS.** The brief is explicit: build the
seam and a mock implementation, so the real one drops in later without
rewriting booking, class, package, membership, penalty, escrow or ledger logic.

Webhook security requirements are listed in the brief §21 and summarised in
`SECURITY_ARCHITECTURE.md`: signature verification, amount and currency
verification, idempotent handling, replay protection. **Never trust
`payment_success=true` from a browser.**

---

## 0.1 Start here — both of these are independent of Phase 8

**Asked directly: can A and B be done before the payment provider? Yes, both.**
And B should be — the earlier advice in this file to build idempotency
*alongside* the provider was over-cautious, for a reason worth stating: the key
store and the replay wrapper are generic HTTP infrastructure, and they protect
endpoints that exist **today**. Only one method — pulling an event id out of a
webhook payload — actually waits for the adapter.

### A. The integration suite

Nothing here depends on any provider. It tests code that already exists.

**Docker is not running on this machine**, so Testcontainers would block you on
setup before you write a line. Skip it for now: the local Postgres on 5434 plus
the schema baseline gives you a real database in three commands, and it matches
how this project already works.

```bash
# a throwaway database with the full schema
PGPASSWORD=<local pw> createdb -h localhost -p 5434 -U postgres fitlink_it
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d fitlink_it \
    -v ON_ERROR_STOP=1 -f src/main/resources/db/baseline_2026_08_30.sql
```

Then keep `./mvnw test` fast and DB-free — that property is worth protecting —
by putting these in `*IT.java` under a `failsafe` execution, or a Maven profile
`-Pit`. Point them at `fitlink_it` with `@DynamicPropertySource` or a
`src/test/resources/application-it.properties`. Add Testcontainers later, when
CI needs it; the tests themselves will not change.

**The four tests, in order of value.** Each targets a fix from §6i/§6j whose
guarantee lives in the database and is currently modelled rather than verified:

| # | Test | Passes because | Prove it by |
|---|---|---|---|
| 1 | Two threads call `releaseHeldPayment` on one HELD payment | `claimForRelease` is a conditional UPDATE | Temporarily replace the claim with a read-then-write; it must start double-paying |
| 2 | Two threads refund 50% of one payment | `findByBookingIdForUpdate` takes `PESSIMISTIC_WRITE` | Swap it for `findByBookingId`; total refunded must exceed the amount |
| 3 | Two threads `consume` one QR credential | `QrCredential.@Version` | Remove `@Version`; both scans must win |
| 4 | Two threads book the same slot | The unique slot constraint | — (this one has never been verified at all) |

**A test that cannot fail is worth nothing here.** Each of the first three
should be written so that reverting the named fix makes it fail — verify that
once, then restore. Phase 4 found two real double-payment bugs precisely
because the tests were written against the broken code first.

Expect `@Transactional` tests to *hide* these races — a single test transaction
serialises everything. Drive each thread through its own transaction (a
`TransactionTemplate` per thread, or call through the service without a test
transaction) or the tests will pass for the wrong reason.

### B. Idempotency — do it before the provider, not with it

**There is a live bug here already.** `POST /api/client-packages/purchase` has
no dedupe and there is **no unique constraint on `client_packages`**, so a
double-tapped button or a retried request creates two packages and two payments
today. Paymob is not involved. The same shape applies to
`/api/client-memberships/purchase`, `/api/classes/{id}/registrations`,
`POST /api/bookings` and `/api/payments`.

Only **webhook** dedupe needs the provider, and barely: the store and the
"have I already processed this event?" check are provider-agnostic; extracting
the event id from a payload is one method on the adapter. Build the mechanism
now; add that method in Phase 8.

**Migration.** New databases take `baseline_2026_08_30.sql` alone (§2); existing
ones take a new `db/phase_am_idempotency_keys.sql`, and the baseline gets re-cut
afterwards.

```sql
CREATE TABLE idempotency_keys (
    id                   bigserial PRIMARY KEY,
    idempotency_key      varchar(200) NOT NULL,
    user_id              bigint       NOT NULL REFERENCES users(id),
    endpoint             varchar(200) NOT NULL,
    request_fingerprint  char(64)     NOT NULL,
    state                varchar(20)  NOT NULL DEFAULT 'IN_PROGRESS',
    response_status      int,
    response_body        text,
    created_at           timestamp    NOT NULL DEFAULT now(),
    completed_at         timestamp
);

-- The atomic claim. Same trick as claimForRelease: the INSERT either wins or
-- conflicts, so two concurrent duplicates cannot both execute.
CREATE UNIQUE INDEX uq_idempotency_key_user
    ON idempotency_keys (user_id, idempotency_key);
```

Four design points, each load-bearing:

1. **The key is scoped to the user.** A key alone would let one client replay
   another's response by guessing a key — a data leak dressed as a retry.
2. **`request_fingerprint` is a SHA-256 of the body.** The same key with a
   *different* body is a client bug, and must return **422**, not a silent
   replay of the wrong response. This is the case people forget.
3. **`state` exists so a concurrent duplicate gets 409** rather than executing
   twice. Insert `IN_PROGRESS`, do the work, update to `COMPLETED` with the
   stored response. A loser on the unique index reads the row: `COMPLETED` →
   replay the stored response; `IN_PROGRESS` → 409, still running.
4. **Absent key ⇒ current behaviour.** Do not make the header mandatory — the
   frontend does not send it yet, and requiring it turns every purchase screen
   into a 400 until the frontend catches up. Make it opt-in, then have the
   frontend send it.

Shape: `IdempotencyService` plus an interceptor or a small wrapper the five
handlers call. An interceptor is tidier but has to buffer the response body;
the wrapper is uglier and obvious. Either is fine — this is not the place to be
clever.

**Tests worth having:** same key + same body twice → one effect, identical
response; same key + different body → 422; different keys → two effects;
concurrent same key → one 2xx and one 409; absent key → unchanged behaviour.
The concurrency one belongs in the suite from A.

### Order, and why

1. **A first.** It is pure verification of code that already shipped, and it
   is what makes B's concurrency test meaningful.
2. **B second**, on top of A, closing a bug that exists now.
3. **Phase 8 last**, dropping the webhook's event-id extraction into a
   mechanism that is already proven.

---

### Verification debt you are inheriting

**The frontend has not been driven against `RoleGuard`.** Phase 2 added
deny-by-default role authorisation across all 319 endpoints, verified by
`RolePolicyCoverageTest` and by unit tests — but nobody has opened the 91
screens and confirmed every call still succeeds for the role that makes it. A
policy entry that is wrong in the strict direction produces a **403 on a
working feature**.

Spot-checked three of the most-restricted endpoints and each is called from a
screen matching its role (`clients/search` from `pages/coach/BrowseClients.tsx`,
`qr/verify` from `pages/qr/VerifyScan.tsx`, `applications/*/review` from the gym
API). That is three of 319.

> **Before the first deployment, run with
> `fitlink.security.role-guard=report`.** It logs every refusal without
> applying it, so real traffic reveals a wrong policy entry without breaking
> anyone. Then switch to `enforce`. `ProductionSafetyCheck` refuses to boot in
> `report` mode, so this is a staging exercise, not a production one.

### Traps specific to this work

- **A deploy failing with "Refusing to start" is `ProductionSafetyCheck`
  working.** Read the list it prints; fix the configuration rather than
  deleting the check (§6h).
- **A new endpoint that 403s for everyone is `RoleGuard` failing closed.** Add
  a rule to `RolePolicy`; do not add a bypass (§6g).
- **The release guard is `claimForRelease`, not the `settlementStatus` check
  above it.** Deciding on that check is exactly the bug that was fixed (§6i).
- **`StoredUrlPolicy` matches literal hosts and does not resolve them.**
  Whoever adds the first server-side fetch of a stored URL must
  resolve-and-check at the point of fetch (§6k).
- **Media validation now runs in `@PrePersist`/`@PreUpdate`** on five entities.
  A *new* media column has to be added to its entity's hook by hand (§6k).

---

## 1. The setup

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend` — Spring Boot 3.4.1, Java 21, Maven |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend` — React 18 + TS + Vite, Tailwind |
| **DB** | Postgres on **port 5434**, db `deeebb`, user `postgres` |
| **Schema** | `ddl-auto=validate` — **hand-run SQL only**, no Flyway/Liquibase. Files in `src/main/resources/db/`. A **fresh** database gets `baseline_2026_08_30.sql` alone (§2); the `phase_*.sql` increments are history, not a runbook. Column reference: [SCHEMA.md](SCHEMA.md) |
| **Secrets** | `src/main/resources/application-local.properties`, gitignored. The import is `optional:` since 2026-08-30 — it had to be, see §6h — but `ConfigPresenceCheck` still fails startup outside production if a required key is missing, so the effect locally is unchanged. Env vars override it. |
| **Product** | Fitness marketplace (clients / coaches / gyms / admin), Alexandria-only, EGP |

**Build** — the default JDK on PATH is 24 and Lombok dies on it:
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -q compile
```
A `TypeTag :: UNKNOWN` error means wrong JDK, not broken code.

**Run a second instance to verify, rather than disturbing the user's:**
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```
A clean boot also proves every entity matches the applied schema. Drop `-o`
(offline) if you have added a dependency.

**Frontend**: `npx tsc --noEmit`. Dev server via the `frontend-verify` launch
config (port 5175, points at backend 8081).

---

## 2. State of play

**Both repos are committed and clean as of 2026-08-30**, with nothing in
flight. Every change described in §6a–§6e is in one of these, each verified
green before it was made:

| Repo | Commit | Contents |
|---|---|---|
| backend | `861ff8f` | 38 files — session-derived identity, coach-only nutrition, the wearable removal, and the fixes listed in §6a |
| frontend | `9edcc26` | 14 files — merged My Progress sections, `/client/workouts` deleted, coach deep-links, `RouteFallback` |
| backend | `40bb770` | the booking actions pinned to the session — §6b |
| backend | `b1a500a` | password reset stops vending tokens — §6d |
| backend | `410e5fe` | the query-parameter / body owner-id sweep — §6e |
| backend | `c98db36` | held payments refund out of escrow — §6c (merged as `9bd1e63`) |
| frontend | `1e911fe` | `completedBy` dropped from `bookingsApi.complete()` |
| backend | `0c54ac3` | the schema baseline a fresh database needs — see below |
| backend | `98259ba` | the waitlist offer actions pinned to the session — §6f |
| backend | `84e901f` | role authorisation, and the two authorisation documents — §6g |
| backend | `890771e` | the production profile, the boot gate and `SECURITY_ARCHITECTURE.md` — §6h |
| backend | `a36b325` | the money-path tests, and the two concurrency fixes they found — §6i |
| backend | `7d857a6` | the QR credential tests; no defects found — §6j |
| backend | `e432f94` | document and URL validation, and the SSRF audit — §6k |
| backend | `36f14cf` | correlation ids, the audit trail and Sentry — §6l |

**Current baseline, checked on the merged tree 2026-08-30: 309 backend tests,
0 failures, clean boot with no schema-validation errors.** Frontend `tsc
--noEmit` and `vite build` clean, `check-i18n` at full en/ar parity.

Sanity check on arrival: `git status` should be clean in both repos, and
`git log --oneline -1` on `frontend` should read `1e911fe`. On `backend` the
head is whichever handoff commit came last — naming it here can only ever be
one commit stale, so check the *shape* instead: the newest commits should be
the handoff, observability (`36f14cf`), the document/URL validation
(`e432f94`), the QR tests (`7d857a6`), the money-path work (`a36b325`), the
production profile
(`890771e`), role authorisation (`84e901f`), the waitlist fix (`98259ba`) and
the schema baseline (`0c54ac3`). Anything newer than those is somebody else's
work, not described here.

`backend` was pushed to `origin/backend` on 2026-08-30 — 13 commits that had
been sitting local, everything from `861ff8f` through the baseline. Local and
remote are level; the old "nothing is deployed anywhere" line refers to running
environments, not to the remote.

**Provisioning a fresh environment is now one file, not a chain.**
`baseline_2026_08_30.sql` is a complete schema snapshot of the local DB — 78
tables, structure only, taken at phase_al. A new environment runs that and
nothing else. See "Provisioning a fresh database" below for why the phase files
cannot do this job.

Still true: no environment other than the local DB exists, so nothing is
deployed anywhere. Anything under §5 (the destroyed dev password hashes, the
duplicated rate limiters, in-memory rate limiting) is also still live — being
committed did not make it fixed.

**The two stale worktrees are gone** (2026-08-30). Both
`.claude/worktrees/` entries were removed and their `claude/*` branches
deleted; `git branch -d` accepted both without `--force`, which is git
confirming neither held a commit missing from `backend`. Only the main
checkout and `main` remain. `funny-noether-82e3b7` carried two uncommitted
files, both superseded — an earlier draft of the `JOIN FETCH` already in
`ClassRegistrationRepository`, and a `launch.json` entry pointing into its own
directory.

Still check `git status` in both before assuming the tree is clean; this line
ages fast.

### Provisioning a fresh database

**Run `db/baseline_2026_08_30.sql` and stop.** Do not follow it with the
`phase_*` files.

```bash
createdb -h <host> -p <port> -U <user> <dbname>
psql -h <host> -p <port> -U <user> -d <dbname> -v ON_ERROR_STOP=1 \
     -f src/main/resources/db/baseline_2026_08_30.sql
```

An earlier version of this section said a fresh environment needed
`phase_ah` … `phase_al` in order. That was wrong and would fail on the first
statement. Those files are increments, and **nothing in `db/` ever creates
`users`, `bookings`, `payments`, `disputes`, `availability_slots`,
`client_packages` or `client_memberships`** — `phase_ah` is pure
`ALTER TABLE disputes`. There is no `phase_a` … `phase_f`, and
`ddl-auto=validate` means Hibernate will not fill the gap. The running local
database was the only complete copy of the schema, which is what the baseline
captures.

Replaying the chain on top of the baseline does not work either: the phase
files are not idempotent — 9 unguarded `ADD COLUMN` (`phase_g,h,i,j,k,l,m,n`),
3 bare `CREATE TABLE`, 8 bare `CREATE INDEX`, 39 `ADD CONSTRAINT` (which
Postgres cannot guard at all). The first duplicate column aborts the
transaction.

Verified 2026-08-30: restores clean into an empty DB, matches `deeebb` exactly
on tables/columns/indexes/constraints (78/682/187/829), and the app boots
against it with no schema-validation error.

New schema changes still go in a **new** `phase_*` file, applied in order to
databases that already exist. Re-cut the baseline when that tail gets long.
If you ever do replay history by hand, note that alphabetical sort puts
`phase_aa` *before* `phase_g` — the real order is single-letter `g`→`z`, then
double-letter `aa`→`al`.

The phase files are kept as history — they record *why* each change was made,
which the mechanical dump cannot. Read them, do not run them. Everything
through `phase_al` is in the baseline; the most recent five were:

| File | What it adds |
|---|---|
| `phase_ah_dispute_partial_refund.sql` | `disputes.paid_amount / refund_percentage / refund_amount` |
| `phase_ai_qr_credentials.sql` | `platform_account`, `qr_credentials`, `qr_scan_events`; settlement columns on `payments` and `client_memberships` |
| `phase_aj_auth_sessions.sql` | `auth_sessions` |
| `phase_ak_email_normalization.sql` | canonicalises stored emails; replaces `uq_users_email` with a unique index on `lower(email)`. Aborts rather than guessing if two accounts already differ only by case. |
| `phase_al_drop_wearable_providers.sql` | narrows the provider CHECK on `oauth_states` and `fitness_connections` to `'STRAVA'` only, and deletes any Garmin/Fitbit rows. |

The schema is not the whole story: `phase_ai`'s work also needs a secret that
lives outside it — `fitlink.qr.signing-key`
(`openssl rand -base64 32`). One was generated locally; other environments need
their own. **Rotating it invalidates every outstanding QR at once** — that is
the intended emergency lever.

---

## 3. The three features built most recently

Read [SECURITY-QR.md](SECURITY-QR.md) for the full threat model. Summary:

### a. Credit is the payout rail

Every completed payment lands in the earner's `credit_balance` at the moment the
money is real. `EarningsCreditService` is the only writer.
`PaymentServiceImpl.record*` calls it right after saving the `payments` row and
`refund*` reverses it, so "paid" and "credited" cannot drift.

Direction differs by stream and this trips people up:
- **Sessions and packages are coach-led** — an independent coach takes 100%; an
  affiliated one takes their share and `coach.affiliatedGym` takes the cut.
- **Classes are gym-led** — the coach takes their agreed share and
  `classSchedule.gym` (the schedule's gym, *not* the coach's affiliation) keeps
  the rest.
- **Memberships** write no `payments` row at all; the gym keeps the whole fee.

`CoachProfile.gymRevenueSharePercentage` stores the **gym's** cut. The gym-facing
UI edits the *coach's* share and `setSessionShare` inverts it.

### b. QR settlement gates everything

A scan is what makes money real. `QrSettlementMode` names the effect, not the
payment method:
- `RELEASE_HELD` — VISA **and CREDIT** behave identically: charged at booking,
  the whole amount parked in `platform_account` (admin's My Credit), released to
  coach/gym on scan.
- `CONFIRM_CASH` — nothing recorded until the scan; the scan *is* the
  confirmation, then the payment is recorded and credited straight to the earner
  (no escrow — the notes are already in their hand).

**Loyalty points are scan-gated for everything.** No points on purchase,
completion or cash-confirm any more. Package sessions award 5; each scanned
membership entry awards 10.

**Membership passes rotate.** Not one reusable pass — the client's app mints a
fresh 60-second credential each time and revokes the previous. A partial unique
index keeps one ACTIVE credential per membership.

The security model, stated the way it must keep being stated: **a QR can be
photographed and nothing prevents that.** What is prevented is *reusing* the
credential — single-use, short-lived, signed, bound to a holder and an authorised
scanner, settled server-side.

### c. Authentication

Opaque 256-bit bearer tokens, stored only as SHA-256 in `auth_sessions`.
Server-side sessions **not JWTs**, deliberately: this app suspends accounts, and
a token that cannot be revoked makes suspension theatre.

- Deny by default (`anyRequest().authenticated()`); `PUBLIC_ENDPOINTS` is the
  short explicit allowlist.
- `/api/admin/**` **and** `/api/auth/admin/**` require ADMIN. The second matters
  — admin creation lives under `/api/auth`, so the first pattern misses it.
- `PATCH /api/disputes/*/resolve` and `GET /api/disputes/open` are ADMIN by route
  rule. Ownership is the *wrong question* there: the person who raised a dispute
  is a party to it, so a party check would let them refund themselves.
- **`OwnershipGuard`** (interceptor on `/api/**`) pins every owner id and record
  id in a path to the session. Refuses with **404, not 403**, so ids cannot be
  probed.
- **`RoleGuard` + `RolePolicy`** (2026-08-30, `84e901f`) run *before* it and
  answer the other question: may an account of this *kind* call this endpoint at
  all. One ordered table covers all 319 endpoints. Refuses with **403** — the
  opposite choice to OwnershipGuard, and deliberately so: a role refusal is
  identical for every id, so it confirms nothing.
  **It fails closed.** An endpoint no rule matches is refused, so a new endpoint
  written without an authorisation decision 403s in development rather than
  shipping open. `RolePolicyCoverageTest` enumerates the real controller surface
  by reflection and fails the build if any endpoint loses its rule — if you add
  an endpoint and it 403s for everyone, that is this, and the fix is a rule in
  `RolePolicy`, not a bypass.
  `fitlink.security.role-guard=report` logs refusals without applying them, for
  proving the table against real traffic. It warns at boot; **it is a bypass and
  must not be what production runs.**
- CSRF stays disabled and that is correct: header auth + `STATELESS`, no cookie
  to ride. **Revisit in the same commit if auth ever moves to cookies.**
- Frontend: token in `localStorage` (`fitlink_session_token`), attached by
  `api/client.ts`; any 401 clears the session app-wide. Boot calls
  `/api/auth/me`, not a cached id. Google sign-in needs the extra
  `/api/auth/google/session` call to get a token.

---

## 4. Gotchas that will cost you time

- **There is no devtools — restart the backend after every change.** A 404 on an
  endpoint you just wrote almost always means the running app has not reloaded.
  (Unmapped URLs used to return *500*; `GlobalExceptionHandler` now handles
  `NoResourceFoundException` and returns 404, so a 500 no longer means "route
  missing".)
- **`Booking`'s slot field is `availabilitySlot`**, not `slot`.
- **Hibernate 6**: derived Spring Data methods that traverse a `@ManyToOne` fail.
  Use explicit `@Query` JPQL. Direct field comparisons work fine.
- **`@Transactional` on a self-invoked method is a no-op.** Spring applies it by
  proxy, so a method calling its own annotated method runs with no transaction at
  all. This silently broke QR consume+settle atomicity; it is now split across
  two beans. Watch for it.
- **Entities loaded in one transaction are detached in the next.** A
  `@Transactional(readOnly = true)` verify step hands the next step an entity
  whose lazy associations are dead proxies. Re-load by id inside the transaction
  that mutates — this also closes the TOCTOU window.
- **LEFT JOIN is load-bearing in the ownership queries.** An unassigned coach, an
  independent coach with no gym, or a class with no named coach makes an inner
  join drop the row and return 0 **even for the record's own client**.
- **Path variables have aliases.** A class registration is
  `classRegistrationId`, `registrationId` *and* `classRegId` in different
  controllers; a membership is `clientMembershipId` and `membershipId`. Any
  cross-cutting guard must match every spelling or it protects a third of the
  endpoints while looking finished.
- **`bookings.availability_slot_id` is uniquely indexed only *partially*** —
  `WHERE status <> 'CANCELLED'`. Cancelling frees the slot.
- **`coach_ratings` has two sources** — a `booking_id` or a
  `class_registration_id`. **Always null-check `getBooking()`.**
- **Postgres `char(n)` is `bpchar`** and fails Hibernate's `varchar` validation.
  Use `varchar(n)`.
- **Admin screens are English-only** and format money with a local `formatEGP`.
  Client/coach/gym screens use `useFormat()` and i18n keys.

---

## 5. Known debt I introduced — please fix or hand to me

1. **Duplicated rate limiters.** `common/util/RateLimiter` already existed, with
   a *better* atomic `compute()` implementation, and is used by
   `FitnessConnectionController`. I did not look first and wrote two more:
   `qr/service/QrRateLimiter` and `auth/service/LoginRateLimiter`. They should
   delegate to the shared one. `LoginRateLimiter`'s reset-on-success is the only
   genuinely new behaviour and would need a small addition to the shared class.
2. **Five dev password hashes destroyed.** My backup-then-overwrite ran in the
   wrong order and the backup captured already-overwritten values. Users
   **16, 17, 18, 28, 31** now have the password `TestPass!234`; their originals
   are unrecoverable. User 27 was restored correctly. Local dev data only.

   **This is why signing in "with the correct credentials" fails.** Those five
   include `abdelrahmaneldeeb10@gmail.com` (31) and the admin
   `abdelrahmaneldeeb19@gmail.com` (16), so the everyday accounts are exactly
   the ones whose password silently changed. All five carry the identical hash
   `$2a$10$Yl48k664/…OLkzC` — same salt and digest, which is the fingerprint of
   one batch write. Confirmed against `BCrypt.checkpw` and by logging in over
   the real API. If someone reports this again, the answer is the password, not
   the login code.

   Separately — and now **fixed**, 2026-08-29 — email was never normalised.
   `findByEmail` was exact-match while nothing trimmed or lower-cased on the way
   in, so a capitalised first letter (which a phone keyboard supplies by itself)
   produced that same "Incorrect email or password" with a correct password.
   Both lookups now match on `LOWER(TRIM(...))` and `phase_ak` makes the
   database agree. **If someone reports a failed login now, it is the password
   above, not the lookup.**
3. **All rate limiting is in-memory and per-instance.** Two backend instances
   each allow the full quota; a restart forgets everything. Redis is the fix.

---

## 6. Genuinely open, by priority

| | Item | Why it matters |
|---|---|---|
| 1 | **Paymob and Google Calendar are simulated** | No real SDK call anywhere. Blocked on credentials and a merchant account, not on code — nothing in this repo can close it. |
| 2 | **TLS termination itself** | The application half is now **done and rehearsed** (§6h): `application-prod.properties` sets `require-https` and `forward-headers-strategy` together, and `ProductionSafetyCheck` refuses to boot with only one. Verified under the prod profile — plain HTTP gets 302, `X-Forwarded-Proto: https` gets 401. Holding a certificate and terminating TLS remains deployment's, and no setting here can do it. |
| 3 | **No refresh-token split; 30-day sessions** | Deliberately left. Sessions are DB rows, `authenticate()` re-reads status and role on *every* request, and revocation is wired into suspension, password change and sign-out-all — so a refresh split would buy little that live revocation does not already give. Revisit if sessions ever move to a stateless token. |
| 4 | **Integration coverage is the hole now, not unit coverage** | 25 backend test files, 309 tests, **0 frontend tests**. Identity, booking-party, waitlist-offer, role authorisation, the production gate, the money paths (§6i) and the QR credential path (§6j) are all covered directly. **What nothing exercises is a real Postgres.** Three phases of concurrency correctness now rest on database primitives no test touches — the unique booking-slot constraint, `lockSingleton()`, `claimForRelease`, the refund row locks and `QrCredential.@Version`. Each is *modelled* in its test (a compare-and-set, a mutex), which proves the service is correct **given** the primitive and nothing about the primitive. That is the single most valuable thing left to build. |
| 5 | **Notifications never leave the database** | `NotificationServiceImpl` writes a row and logs a line. No push, email or SMS, so a client only learns a booking was cancelled if they open the app. Waitlist offers suffer most — they expire on a timer nobody is told about. Delivery is a swap inside one class; the translatable key/params shape is already right. **Not to be confused with the audit trail added in §6l** — that records what happened for operators, not for users. |
| 6 | **No file *storage* exists — but documents are already being uploaded** | This row used to read "no file upload exists". That was true of the architecture and **false of the data**, which is how it went unnoticed: a coach's certification arrives as a base64 `data:` URL and is written to an unbounded `TEXT` column, from a **public** endpoint. Bounded and type-checked since §6k, but the documents still live in the database rather than object storage, there is no malware scanning, and profile/gym/panorama images remain client-supplied URL strings. See [FILE_SECURITY.md](FILE_SECURITY.md). |


**Closed recently, kept here so nobody re-opens them:** password reset no longer returns the token (§6d, `b1a500a`) — though the *feature* is still unavailable until somebody implements `PasswordResetDelivery`, which is why item 5 below still matters — and the held-payment refund double-funding (§6c, `c98db36`).
### 6a. Closed since the last rewrite

> Everything under this heading is **committed** — backend `861ff8f`,
> frontend `9edcc26`. See §2.

#### The 2026-08-29 batch

**Product changes, all client- or coach-facing.**

- *My Progress* (`/client/health`) is now the one place a client looks at
  themselves. It had **two** workout collapsibles stacked ("Upcoming Workouts",
  "Completed Workouts"); they are one **Workouts** section with an
  Upcoming | Completed toggle, reusing the pill control from My Bookings. Its
  two health-note sections ("Add a Health Note" above "Health Notes") are
  likewise one — the add form sits inline above the list behind an Add/Cancel
  toggle.
- **`/client/workouts` is deleted**, page and route. It duplicated the merged
  section exactly — same endpoints, same seeding rule, same form. Its one extra
  touch (a hint saying the form was pre-filled from the coach's plan, which was
  *hardcoded English*) was ported into My Progress as a proper
  `client.workouts.logPrefilledHint` key. The Profile row that linked to it is
  gone too.
- **Clients can no longer author nutrition.** `saveOwnPlan`, `deleteOwnPlan`,
  `reuse` and their grocery twins are removed from controllers *and* services,
  so nothing can re-expose them by adding a mapping. What remains for a client
  is following a plan (`markCompleted`), ticking off shopping
  (`setItemPurchased`) and asking a coach (`/requests`). `DietPlanSource.CLIENT`
  is kept for historical rows; there were none, so nothing was orphaned.
- **A coach may write one diet plan and one grocery list per client per calendar
  day.** Counted separately, so both are possible on one day but not two of
  either. The cap counts **creations, not saves** — editing the plan already
  written stays free, because blocking that makes a typo uncorrectable until
  tomorrow. Bounded by `createdAt >= LocalDate.now().atStartOfDay()`, so it
  resets at local midnight rather than rolling 24 hours.
  Note this is *not* redundant with `uq_diet_plans_client_date`: that constraint
  allows one plan per **plan_date**, so a coach could otherwise write plans for
  the 30th and 31st both today.
- **Coach → My Clients** rows for *active* packages now carry "Diet plan" and
  "Grocery list" buttons that deep-link into the existing coach pages with the
  client preselected (`?clientProfileId=&clientName=`) and a blank draft open.
- **Wearables are gone.** `GARMIN` and `FITBIT` removed from the enum,
  `FitnessProviderKind` and `WearableFitnessProvider` deleted, `kind` dropped
  from the connection response, `phase_al` narrows the DB CHECKs. Strava is the
  only provider. The intended replacement — pushing FitLink workout plans *to* a
  band — was dropped after checking: Garmin can do it only behind
  developer-program approval, Fitbit's public API has no structured-workout
  push, and Whoop's is read-only.
- **A real 404 and a real error page.** `pages/RouteFallback.tsx` exports
  `NotFound` (wired as `path: '*'` inside all four role layouts plus a global
  one) and `RouteError` (wired as `errorElement` on every top-level branch).
  React Router's "Unexpected Application Error! 💿 Hey developer" panel is no
  longer reachable. The action is role-aware — client/coach/gym to their own
  home, admin to the dashboard, no session to sign-in.

**Security: caller-declared identity is gone from every endpoint that had it.**

`OwnershipGuard` reads **path variables only** — never a query parameter, never
a body — and an endpoint with *no* path variables is not checked at all. Any
endpoint taking its owner as `?userId=` or a body field was therefore
unguarded unless someone remembered. New `auth/service/SessionOwnership`
resolves the caller's own profile from the security context and refuses any
other, with **404 rather than 403** for the guard's own probe-resistance
reason. It offers `requireOwnClientProfile`, `requireOwnCoachProfile` and
`requireOwnParty` (role *and* id, for either side of a booking).

Wired into: class registration, both waitlist joins, the coach position
application, loyalty-perk redeem, and all three reschedule endpoints.

Two of these were live exploits, and both are regression-tested by name in
`SessionOwnershipTest`:

- `POST /api/classes/{id}/registrations` took `clientProfileId` from the body.
  Any signed-in client could register a stranger for a class and, on a card or
  credit method, **charge them**. Verified live: 404 for another client, 201 for
  your own.
- The reschedule endpoints took `approverProfileId` **and** `approverRole`, and
  checked only that the pair was consistent with the booking. Both halves came
  from the caller, so the requester could approve their own request wearing the
  other side's identity — a coach proposes, then approves as `CLIENT` with the
  client's real id, and reschedules (and charges) a client who never agreed.
  The role now comes from the session. The guard already gated `requestId`, so
  this was never open to an outsider — only to the other party, which is the
  population that matters.
- `POST /api/loyalty-perks/{perkId}/redeem?clientProfileId=` let any account
  **burn another client's points**. Verified live: attack 404s, victim's balance
  unmoved at 125, and the caller's own redemption still works.

**Also fixed.**

- `ClassAttendanceAutoCompletionScheduler` threw `LazyInitializationException`
  on **every run** since it was written — it read registrations outside a
  transaction, then touched `classSchedule.classDate` on a detached LAZY proxy.
  The query now `JOIN FETCH`es both associations, and `markAttended` is wrapped
  per registration so one bad row no longer aborts the run and strands every
  candidate behind it. Verified on a live boot: all five overdue registrations
  marked attended.
- **Login rejected correct credentials.** See §5.2 — `findByEmail` was
  exact-match. Fixed in code and in `phase_ak`.
- `setUserStatus(id, "SUSPENDED")` did not cascade while `suspendUser()` did, so
  the same admin action left sessions alive depending on the endpoint. Never
  exploitable (`authenticate()` re-checks status every request) but "suspended"
  meant two things in the database.
- `GlobalExceptionHandler` now returns **404** for `NoResourceFoundException`
  instead of 500-with-a-stack-trace-per-hit.
- `fitlink.security.require-https` added, default off locally; **on and paired
  with `server.forward-headers-strategy` under the `prod` profile** (§6h).

**Known cost.** Dropping the second fitness provider made
`OAuthStateServiceTest`'s cross-provider replay test unwritable — it needs two
providers to exist. The guard is still in `OAuthStateService` and still
correct; the assertion is preserved as a comment at the exact spot, to restore
in the same commit that adds a provider. That is why the count went 44 → 43.

---

#### Earlier in the same batch

**The ownership long tail is done.** `OwnershipGuard` now covers 23 further path
variables through a route-scoped dispatcher, backed by 24 new queries on
`AccessLinkRepository`.

Two things about it are worth knowing before editing it:

- **Rules match on the route, not the variable name.** They have to.
  `requestId` is a diet, grocery, workout *and* reschedule request; `slotId` is
  a coach's own calendar entry on one route and a queue anyone may join on
  another. A name-keyed rule locks legitimate callers out of half of them —
  which is exactly what an earlier draft of this did to the waitlist and
  reschedule endpoints before a live test caught it.
- **Every branch fails closed.** An id on a route not listed in
  `longTailAllowed` is refused. A new endpoint reusing one of these spellings
  gets a 404 until somebody adds it, which surfaces on first call, rather than
  inheriting a rule written for a different resource, which surfaces never.

Note the split between *seeing* a record and *acting* on it: endpoints like
`/api/invitations/{id}/respond` carry no owner id at all, so the guard is their
only authorisation and admits one party. Those queries are named `…By`;
visibility ones are `…VisibleTo`. Being registered for a class passes
`classScheduleVisibleTo` — you cancel your own place through it — but capacity
and the roster go through `classScheduleStaffedBy` instead.

**Class refunds now return what was actually paid** (§6 item 3 in the old list,
decided by the user). `ClassScheduleServiceImpl.deactivate` and
`SuspensionCascadeService.cancelAndRefundRegistrations` both credited the
client `classSchedule.priceEgp` and never reversed the gym's earning, so the
platform funded every gym-cancelled class out of nothing — and clients who paid
nothing (membership-covered, or unconfirmed cash) were credited full list price
anyway. Both now call `refundPortionOfClassPayment` and credit the figure it
returns, which is capped at what each party was actually paid.

Verified live: a class with two registrants, one who had paid 150 and one with
no payment row at all. The payer was credited 150, the non-payer nothing, and
the gym was debited exactly 150. Under the old code both would have received
150 and the gym would have kept its share.

### 6b. The booking actions now read the party from the session

Committed as `40bb770` (backend) and `1e911fe` (frontend).

`coach-cancel`, `complete` and both session-note endpoints carried the same
weakness the reschedule endpoints did: the service checked the passed
`coachProfileId` against the booking, but **both halves came from the caller**,
so the booking's *client* satisfied it by passing the coach id printed on the
booking they were already looking at. `OwnershipGuard` does not help — it pins
`bookingId`, which the client legitimately owns. The population this excludes
is the other party, which is the population that matters.

- **coach-cancel was worth more to the client than their own cancel path.** A
  coach cancellation refunds in full regardless of notice, where cancelling
  normally runs `chargeForLateBookingCancellation`; it also charges the coach a
  flat fee and records a strike, and `STRIKE_THRESHOLD` strikes flags the coach
  for admin review.
- **`complete` had no ownership check at all**, and completion is not neutral —
  it consumes a package credit and can charge the coach for a missing online
  plan. `completedBy` was a free string from the body, so a caller could stamp
  `"SYSTEM"` on a manual completion and make it read as the auto sweep. Nothing
  legitimate does that over HTTP (`BookingAutoCompletionScheduler` calls the
  service directly), so it is pinned rather than accepted, and the endpoint
  routes through a new `completeBookingAsCoach` that checks the booking against
  whoever is asking.
- **Session notes are private to the coach**, and the client could pass the
  coach's id to read what was written about them and to overwrite it.

All four resolve the coach from the session via `SessionOwnership`, exactly as
reschedule does. Admins keep the explicit-addressing bypass.

Verified live on seeded bookings, both parties signed in: the client is stopped
at the identity gate with 404 `"Not found."` on every endpoint, while the coach
passes it and is stopped only by business rules — and completing with
`{"completedBy":"SYSTEM"}` in the body stored `COACH`. 11 new tests in
`BookingActionOwnershipTest`, each refusal also asserting the service was never
reached. 43 → 54.

### 6c. Held payments refund out of escrow, not off the coach

Committed as `c98db36`, merged to `backend` as `9bd1e63`. Written in a
parallel session, then reviewed, re-tested (61 green on its own branch, 77 on
the merged tree) and committed here.

- **`PaymentServiceImpl.reverseSplit`** now branches on `settlementStatus`.
  HELD returns the money via `debitPlatform(clientRefund)`; RELEASED debits
  the coach and gym exactly as before. One place, and it covers all three
  refund paths.
- **`PaymentServiceImpl.releaseHeldPayment`** — a knock-on the fix itself
  created, not pre-existing. Once a partial refund can take money out of
  escrow, releasing `payment.getAmount()` on the later scan overdraws the
  platform, because `amount` deliberately never moves on a partial refund. It
  now debits `heldRemainder(payment)` = coach payout + gym payout, which
  equals `amount` until something is refunded, so unrefunded payments behave
  identically. **Anyone re-deriving this fix will hit this second.**
- **`PaymentRepository.countBySettlementStatus`** gained
  `AND p.status = 'COMPLETED'`. This one *is* pre-existing. A fully refunded
  HELD row holds nothing and can never be scanned, but still counted toward
  the admin dashboard's `heldPayments` — the exact false "something is stuck"
  signal that number exists to give.

`settlement_status` is deliberately **not** flipped on refund: a REFUNDED row
stays HELD, which reads oddly but is true — it was never released — and with
the count filtered it misleads nobody. Change it if you disagree.

Test: `EscrowRefundTest`, 7 tests, mocked `EarningsCreditService`, no DB.
Negative control was run: reverting `PaymentServiceImpl` alone fails exactly
4, and both `ReleasedSession` cases pass with and without the fix, which is
the evidence that released-payment behaviour is untouched.

Verified live too, on a seeded 200 EGP VISA booking through the real
`coach-cancel` endpoint with a bearer session, so `OwnershipGuard` was in the
path: platform 500 → 300, coach 0 → −100, client 0 → +200. The escrow returns
the 200, the client's credit nets it out, and the coach is left with only the
100 cancellation penalty instead of the −300 measured before the fix.

### 6d. Password reset no longer vends tokens

Committed as `b1a500a`.

`/api/auth/forgot-password` is public and returned the reset token in its
response body, so naming an email address was enough to take the account: ask
for the token, post it to `/reset-password`.

- The token never leaves the server unless
  **`fitlink.security.password-reset-expose-token`** is switched on. Off by
  default; local development only; the app logs a loud warning at boot when it
  is on, because the real risk is somebody setting it once and not noticing it
  travelled.
- **`PasswordResetDelivery`** is the seam for real mail. Its default
  implementation reports `isConfigured() == false`, and it deliberately does
  not log the token either. Wiring SMTP means providing another
  implementation — nothing in the service, controller or response shape moves.
- With no channel and the flag off the endpoint answers **503**, rather than a
  200 that lets the frontend's "check your email" screen promise mail that
  will never arrive. Identical for every caller, so it leaks nothing.
- **An enumeration oracle the old code thought it had closed** is gone. The
  two branches differed in message *and* in whether the token field was
  present, so either half told an unauthenticated caller whether an address
  was registered. One message now, for every outcome, and an unknown address
  mints nothing and invalidates no outstanding link.

Note the practical consequence: **password reset does not work for end users
right now**, by design, and that is the honest state rather than a regression.
It stays that way until somebody implements the delivery interface; see the
closed-items note under §6's table.


### 6e. The owner-id sweep — everything outside the path is now pinned

Committed as `410e5fe`. All **27** endpoints taking an owner id as a query
parameter or a body field were checked once each: **13 were open, 14 were
already safe.** This is the surface `OwnershipGuard` structurally cannot see,
because it reads path variables and nothing else.

**The lesson worth carrying:** "the service checks the id against the record"
is *not* sufficient on its own. It is only as strong as the set of people the
guard admits to that record. `bookingVisibleTo` resolves to the client, the
coach **and** the coach's gym manager, so on the rating endpoints the
counterparty could pass the client's real id — printed on the record they are
both looking at — and submit the client's rating of themselves. Identical in
shape to the coach-cancel bug in §6b. When auditing one of these, always ask
who else the path record admits.

Fixed: booking creation and both purchases (no path variable at all, and
`useCredit` spends the named client's balance); all four rating endpoints; the
three fitness-connection endpoints (new `SessionOwnership.requireOwnUserId`,
since a connection belongs to the account rather than to a profile); coach
inquiries; health-metric annotations (the check there was a *relationship*, not
an identity); and promo validation plus coach recommendations, both read-only
leaks.

Confirmed already safe, and deliberately unchanged: the four gym-led endpoints
whose body names a counterparty rather than the caller — reassign-coach,
invitations, class creation, assign-coach — are pinned by their gym path
variable; loyalty-perk and promo-code creation sit under `/api/admin/**` and
are ADMIN by route rule; the penalty appeal already checks the claimed user is
the charged party; and the waitlist endpoints were done in `861ff8f`.

> **That last clause was wrong, and cost a vulnerability.** `861ff8f` pinned
> the two *join* endpoints. `leave`, `confirm-slot` and `confirm-class` were
> not pinned, and the comment above them in the source claimed they were —
> which is why re-reading the file did not catch it. Closed 2026-08-30 in
> `98259ba`; see §6f.

The residual risk on the penalty appeal is worth naming: it is safe *because*
a charge is reachable only by the party charged. If a charge ever becomes
visible to a second party, it inherits the rating bug automatically.

### 6f. The waitlist offer actions (`98259ba`, 2026-08-30)

`leave`, `confirm-slot` and `confirm-class` took `clientProfileId` as a
required query parameter and handed it straight to the service.

`findOwnedEntry` *does* check ownership, which is why the file read as covered:
it refuses an entry that does not belong to the `clientProfileId` it was given.
But both halves came from the caller. That is self-consistency, not
authorisation — a victim's `entryId` together with the victim's own
`clientProfileId`, a matched pair readable by anyone who can see their waitlist
position, satisfied it exactly.

`confirm-slot` is the one that hurt: it reaches `createBooking` with a payment
method, so the request created a real, charged booking in the victim's name.

All three now resolve through `sessionOwnership.requireOwnClientProfile`. The
parameter is still accepted and is now optional — omitting it acts as the
caller. `WaitlistOfferOwnershipTest` drives the controller with a real
`SessionOwnership`; 6 of its 9 cases failed against the old code, and every
refusal asserts the service was never reached, so it proves nothing was booked
rather than only that an error came back.

### 6g. Role authorisation (`84e901f`, 2026-08-30) — Phase 2 of the security brief

Beyond four `hasRole("ADMIN")` matchers there was no role enforcement at all:
CLIENT, COACH and GYM_MANAGER were interchangeable everywhere ownership did not
happen to intervene. `RolePolicy` + `RoleGuard` close that; see the summary in
§4 and the two new documents:

- **[AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md)** — intent per resource
  and role, *including where the model is weak*. Read the closing section
  before trusting it: ADMIN is unconditional, coach relationships never expire,
  and role is bound to the account rather than the context.
- **[SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md)** — all 319
  endpoints with their role rule, ownership mechanism and source line.
  Generated from the compiled surface, so regenerate it rather than hand-editing.

`GET /api/clients/search` is what the gap cost: it browses every client by name
and gender, has no id in the path, and so no ownership rule applied — any
signed-in account could read the client directory, other clients included.
Verified both ways against a live instance: in `report` mode (the old behaviour
exactly) a CLIENT session gets 200 and another client's details; in `enforce`
it gets 403.

**Still open from the brief's own Phase 2 list:** nothing.

### 6h. Production configuration (`890771e`, 2026-08-30) — Phase 3 of the brief

**There was no production profile at all**, so deploying safely meant
remembering a list of settings. There is now
`src/main/resources/application-prod.properties`, active with
`SPRING_PROFILES_ACTIVE=prod`, and a gate that refuses to start without it.

> **A hard production blocker, found while writing that profile.**
> `spring.config.import` named `application-local.properties` **without**
> `optional:`. That file is gitignored, so it is not in a built image, and a
> mandatory import of a missing resource stops the context before anything else
> runs. **A deployed instance could never have started**, whatever environment
> variables were set — and the first deploy would have failed looking like a
> build problem. The import is optional now; `ConfigPresenceCheck` keeps the
> fail-fast local behaviour, scoped to non-production.

Also closed:

- **CORS could not express a production origin.** The list was hard-coded to
  localhost, private ranges and ngrok. A Cloudflare Pages deploy would have had
  reads work and every write refused as an invalid CORS request. Now
  `fitlink.security.cors.allowed-origins` (exact, https, required in prod) and
  `fitlink.security.cors.allow-dev-origins` (the patterns, off in prod).
- **CSP and Permissions-Policy** added — the two headers the brief asks for that
  were missing. HSTS, frame-deny, referrer-policy and nosniff were already there.
- **`ProductionSafetyCheck`** refuses to boot the prod profile with any
  development bypass on, listing every problem at once. It is an
  `EnvironmentPostProcessor`, not a bean: as a `@PostConstruct` it lost its
  message to whichever bean failed first.

**If a deploy fails with "Refusing to start", read the list it prints** — it
names each setting and what it would have caused. Fix the configuration; do not
remove the check.

Rehearsed both ways under the prod profile: a bad config refuses with its
checklist, a correct one boots, plain HTTP gets 302 and `X-Forwarded-Proto:
https` gets 401.

**One caveat worth carrying:** `forward-headers-strategy=framework` trusts
`X-Forwarded-*` from whatever connects to the app. That is safe only while
Railway's edge is the sole ingress. If the app ever becomes directly reachable,
a client can forge `X-Forwarded-Proto: https` to defeat the HTTPS requirement,
and `X-Forwarded-For` — which the login rate limiter keys on — becomes
spoofable.

New reference: **[SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md)** —
authentication, the three authorisation layers, transport, CORS, the
Railway/Neon/Pages requirements, and a closing table of what is **not** built.

**Phase 8 remains untouched** — no provider abstractions for payment, email,
SMS or storage. Four of the brief's six
documents exist; `SECURITY_REVIEW.md` and `PAYMENT_INTEGRATION_READINESS.md`
belong to those phases.

### 6i. The money paths (`a36b325`, 2026-08-30) — Phase 4 of the brief

**The concurrency tests found two real bugs.** Both were written first and both
failed against the code as it stood:

- **A held payment could be released twice.** 3 of 200 rounds, worst case
  paying out 400.00 against a 200.00 payment. `releaseHeldPayment` read
  `settlementStatus`, decided, then wrote — so two threads both saw HELD and
  both credited the coach.
- **Two concurrent 50% refunds returned 410.00 against a 200.00 charge.** A
  refund is a read-modify-write over the payout columns and each reader saw the
  same stale remainder.

Neither was hypothetical: each request is its own transaction, `Payment` has no
`@Version`, nothing locked the row, and a QR scan can be retried or duplicated.

Fixed at the database. `PaymentRepository.claimForRelease` is a **conditional
UPDATE** — the "is it still HELD?" predicate runs in the same statement that
changes it, so exactly one caller gets a 1 back. The three refund paths read
through **`PESSIMISTIC_WRITE`** finders (`findBy…ForUpdate`), because a refund's
new values depend on the old ones and a percentage, which a conditional UPDATE
cannot express. No schema change for either.

> **If you touch `releaseHeldPayment`, the guard is `claimForRelease`, not the
> `settlementStatus` check above it.** That check is a cheap early-out for the
> ordinary case. Deciding on it is exactly the bug that was fixed.

**What the tests prove, and what they do not.** The suite has no database, so
both primitives are *modelled* — the conditional UPDATE as a compare-and-set,
the row lock as mutual exclusion — and what is established is that the service
is correct **given** them. That the primitives hold is Postgres's job and
nothing here checks it. The same is true of the unique booking-slot constraint
and `lockSingleton()`. **A green suite is not evidence the money paths are
concurrency-safe end to end.**

The other three files passed first time, which is worth recording as a result:
`MoneyConservationTest` (the client is owed exactly what was taken back, swept
across the amounts and percentages where rounding bites), `EscrowReleaseTest`
(duplicate release, release after refund, partial-refund-then-release) and
`PenaltyLedgerTest` (a penalty is a transfer — the client loses exactly what
the coach gains).

**Not done in Phase 4: §19 idempotency.** Release is now idempotent via the
claim, penalty payoff is idempotent and tested, and refunds are capped — but
there is **no idempotency-key mechanism** for purchase, booking creation, class
registration, or a payment webhook. It needs a key table, a migration and
wiring into four purchase paths, and it belongs with the `PaymentProvider`
abstraction in Phase 8, whose webhook handler is its main consumer.

### 6j. The QR credential path (`7d857a6`, 2026-08-30) — Phase 5 of the brief

**No defects found.** The design in [SECURITY-QR.md](SECURITY-QR.md) held
everywhere it was pushed on; 49 cases across three files all passed first time.
The value here is coverage, not a fix — worth saying, because a phase that
changes no production code can otherwise look like it did nothing.

What is now pinned: 1000 mints all distinct; a token signed with a **different
key** refused (which is what makes key rotation a real emergency lever); an
edit at **every character position** refused; spliced MACs, truncation and
version downgrade all returning the same uniform `false`, so no rejection is an
oracle. The state machine (revoked / used / expired). The holder can **never**
redeem their own credential, and an independent coach's session admits no gym.
Eight threads racing one credential over 200 rounds, exactly one winner.

> **One test is subtler than it looks.** The *order* of the checks is pinned —
> revoked and expired are both reported ahead of not-authorised, so a refusal
> never reveals whether the scanner would otherwise have been allowed. A later
> tidy-up that reorders them turns every refusal into an information probe, and
> without that test nothing would catch it.

**A documentation correction.** The threat table's concurrency row already read
"Verified under test" when no QR test existed anywhere in the repo. It is true
now, and SECURITY-QR.md has a new section separating what actually runs from
what is still only asserted — **rate limiting, the audit trail,
impossible-travel detection and the TTL values have no tests at all.**

**The two halves of settlement.** A scan that loses the redemption race must
also not release escrow. `QrCredential.@Version` guards the credential;
`claimForRelease` (§6i) guards the payment. Consuming the credential once does
not by itself stop a second settlement attempt arriving by another route, so
both are needed — if you change one, look at the other.

### 6k. Documents and URLs (`e432f94`, 2026-08-30) — Phase 6 of the brief

> **"FitLink has no file upload" was true of the architecture and false of the
> data**, which is exactly why it survived several audits. A coach's
> certification arrives as a base64 `data:` URL in a JSON field and is written
> to an unbounded `TEXT` column. That is an upload; travelling as JSON rather
> than multipart changes nothing about what it is.

And `POST /api/auth/register/coach` is **public** by necessity, so an anonymous
caller could write an arbitrarily large blob of anything into the database,
repeatedly, with no account. Spring Boot puts no ceiling on a JSON body by
default and none was configured.

- **`StoredDocumentPolicy`** — 5 MB cap, checked against the *encoded* length
  before decoding so an enormous string never gets a decoded copy allocated;
  and the file's own **magic bytes** must match its declared type. A `data:`
  URL states its own MIME and the sender writes it, so a file claiming
  `application/pdf` whose bytes begin `<script>` is stored XSS waiting for a
  renderer — and the renderer will be an admin's browser during document
  review. `text/html`, `image/svg+xml` and `application/javascript` are refused
  outright; SVG is a script container, not an image.
- **`StoredUrlPolicy`** — the five pointer fields (`profile_image_url`,
  `photo_image`, `cover_image`, `panorama_image`, `google_maps_url`) restricted
  to http/https, plus loopback, RFC 1918 and the cloud metadata endpoints.

> **The address half guards a fetch that does not happen yet, on purpose.** A
> thumbnailer, link preview or PDF export embedding a coach photo would each
> turn a stored `169.254.169.254` into credential theft, and none would look
> like a security change while being written. It matches literal hosts and does
> **not** resolve them — whoever adds the first server-side fetch of one of
> these fields must resolve-and-check *at the point of fetch*.

**SSRF audit: no risk in the current code.** One outbound client, destinations
are compile-time Strava constants, and nothing fetches any stored URL.

Also corrected a test from §6j. Its every-position tamper sweep was
intermittently wrong: a 16-byte MAC is 22 base64 characters carrying 128 bits,
so the final character's low 4 bits are unused and several values decode to the
identical MAC. Base64's property, not a weakness, and harmless because lookup
is by exact SHA-256. Recorded in SECURITY-QR.md because it means **the token
string is not canonical** — which matters to anyone rate-limiting or
deduplicating scan events by it.

New reference: **[FILE_SECURITY.md](FILE_SECURITY.md)** — the R2 target
architecture, public/private split, file authorisation model, upload
validation, the 360-tour isolation rule, the SSRF audit, and what is still
open.

### 6l. Observability (`36f14cf`, 2026-08-30) — Phase 7 of the brief

Three things that did not exist: a way to follow one request across layers, a
record of what happened, and any error monitoring at all.

- **`CorrelationIdFilter`** — every request gets an id, in the MDC, on every
  log line, echoed as `X-Request-Id`, tagged onto every Sentry event and
  recorded in every audit entry. A user quoting the header from a failed
  request leads straight to their own log lines.
- **`AuditLog`** — structured `key=value` entries on a dedicated
  `fitlink.audit` logger. Wired into login success/failure, authorisation
  denials, escrow release and every refund path.
- **Sentry** — off without a DSN, so development and the test suite are
  unaffected. `SentryConfig` scrubs explicitly.

> **The `X-Request-Id` header is untrusted input.** A caller supplies it and it
> goes straight into a log file, so a newline in it would let them write their
> own log lines — including plausible-looking audit entries. Anything outside a
> conservative alphabet is **replaced**, not rejected: the header is a
> convenience and refusing a request over it would turn a cosmetic problem into
> an outage. It is cleared in a `finally` because Tomcat reuses threads, and an
> inherited id makes the logs *confidently wrong*, which is worse than having
> none.

**Redaction is the writer's job, not the caller's.** `AuditLog` redacts by key
*and* by value shape — a run of 40+ token-alphabet characters is replaced,
because a session token, a QR credential and a reset token all look like that,
and passing one under an innocent key is easy and invisible. A `data:` URL
becomes `[document]`.

**One deliberate PII exception:** a *failed* login records the email address,
because detecting credential stuffing against a particular account needs it.
Successes record the user id instead.

**QR redemption was already audited** and is left alone — `QrAuditService`
writes `qr_scan_events` rows, which is durable in a way log lines are not.

**Sentry never sees 4xx.** The brief's 0.3% target is a *server*-error target;
counting expected 401s would bury the signal under how many people mistype a
password. The `Authorization` header, cookies and the whole request body are
scrubbed before send — that header is a **live bearer token**, and this is the
one integration where a mistake is irreversible.

**Still to do, in the Sentry UI rather than in code:** an alert on the 5xx rate
crossing 0.3%, an alert on database-connection failures, and a release marker
per deploy.


---

## 7. How this work was verified

220 backend tests cover identity rules, Google linking, token crypto, OAuth
state, password-reset exposure, the ownership rules, the waitlist offer
actions, role authorisation, the production configuration gate, the money
paths (conservation, escrow release, penalties, concurrency) and the QR
credential path (forgery, tampering, the verification state machine,
concurrent redemption). There are **no frontend tests and no integration
tests**, so most verification
is still: boot a second instance on 8081, drive it with `curl`/Python over the
real HTTP API, and assert against the database. For the frontend, drive the
real UI in the browser preview.

**Ports — this will cost you ten minutes otherwise.** The FitLink frontend dev
server is **5173**. Port **5174 is a different project of the user's entirely**
("Tabeeby", a doctor-booking app); opening it and wondering why FitLink looks
wrong is a trap. The user usually has the backend already running on **8080**
with older code — leave it alone and use 8081.

**Signing in as a test user in the preview browser.** Clicking the login button
frequently times out against a hidden pane. Faster and more reliable: create
the user over the API, then inject the session and navigate, via
`javascript_tool`:

```js
localStorage.setItem('fitlink_session_token', '<token from /api/auth/login/password>')
localStorage.setItem('fitlink_session_user', JSON.stringify(userFromLoginResponse))
localStorage.setItem('fitlink_session_pid', '<client_profiles.id>')
localStorage.setItem('fitlink_auth_purged_v1', '1')   // skips the legacy purge
location.href = '/client/health'
```

`fitlink_session_pid` is the **profile** id, not the user id, and the login
response does not contain it — read it from `client_profiles`/`coach_profiles`.
When pane clicks time out, drive the page with `javascript_tool` instead
(`[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'X').click()`).

**If you seed or mutate dev data, snapshot first and restore after** — and write
the snapshot to a path you will not overwrite on the next round (see §5.2 for
what happens otherwise). Check for residue at the end: `auth_sessions`,
`qr_credentials`, `qr_scan_events`, unused `password_reset_tokens`, and any
balances you moved.

**Deleting a seeded booking has an order.** `penalty_charges` carries an FK
to `bookings`, so removing a coach-cancelled booking fails until the penalty
row goes first. And note coach cancellation writes **no `payments` row of type
PENALTY** — it debits `credit_balance` and writes `penalty_charges` only, so
looking for the charge in `payments` finds nothing and reads as "no penalty
was taken".

**Seeding a bookable session, since this cost real time.** The local DB has
almost no live bookings — as of 2026-08-29, two, both `COMPLETED`. To exercise
anything needing a `CONFIRMED` booking you have to make one:

- `availability_slots.start_time` is a **`time`**, not a timestamp; the date is
  a separate `slot_date` column. `WHERE start_time > now()` fails with a type
  error rather than returning nothing.
- A client may hold **one booking per coach per calendar day**. Seeding two
  bookings against the same coach needs two different `slot_date`s, and coach 1
  only has slots on a handful of Mondays.
- Users **18** (`tamerah@gmail.com`, COACH, coach profile 1) and **31**
  (`abdelrahmaneldeeb10@gmail.com`, CLIENT, client profile 2) are both in the
  known-password set from §5.2, so you can drive **both sides** of a booking
  between them — which is what the party-vs-party ownership rules need.

**`platform_account` is the table you will forget to snapshot.** Booking with
VISA credits the *whole* amount into it as escrow (`settleOrHold`), so seeding
moves money there even though nothing in `bookings`/`payments`/`coach_profiles`
points at it. A restore that covers the obvious tables still leaves it inflated
— this happened, and it silently becomes the next session's baseline. Snapshot
it explicitly, or take a full `pg_dump` (the whole DB is ~6.5 MB, so there is
no reason not to) and **verify the dump reads back before mutating anything**.

Sequences are not rolled back by `DELETE`, so a clean restore still leaves
gaps between `max(id)` and the sequence. That is normal Postgres; do not
`setval` a database the user's own instance is running against.

Decoding a QR in a test needs the real library:
```bash
java -cp "$(cat cp.txt)" DecodeQr.java pass.png   # ZXing, see the QR test notes
```

---

## 8. Where the code lives

| Concern | Package |
|---|---|
| Auth, sessions, ownership | `com.example.fitlink.auth` — `service/AuthSessionService`, `service/SessionOwnership` (**owner ids outside the path**), `web/TokenAuthenticationFilter`, `web/OwnershipGuard` (**path variables only**), `web/RolePolicy` + `web/RoleGuard` (**which role may call what; fails closed**), `repository/AccessLinkRepository` |
| QR credentials | `com.example.fitlink.qr` — `service/QrTokenService` (crypto), `QrCredentialService` (issue/verify), `QrSettlementService` (what a scan does), `QrVerificationService` (orchestration) |
| Money | `com.example.fitlink.payment` — `PaymentServiceImpl`, `EarningsCreditService`, `CashPaymentService` |
| Platform escrow | `com.example.fitlink.platform` |
| Nutrition (coach-authored only) | `com.example.fitlink.nutrition` — `CoachDietPlanServiceImpl` / `CoachGroceryListServiceImpl` hold the once-per-client-per-day cap |
| Security config | `common/config/SecurityConfig`, `common/config/WebMvcConfig` |
| Frontend: client self-view | `src/pages/client/Health.tsx` is **"My Progress"** — metrics, weight, health notes *and* workouts. Not `Reports.tsx`, which is dispute reports. |
| Frontend: 404 / errors | `src/pages/RouteFallback.tsx` — `NotFound` and `RouteError`, wired in `src/router/index.tsx` |

---

## 9. Working with the knowledge graph

Both repos have one; prefer the merged index:

```bash
graphify query "<question>" --graph /Users/deeebb/IdeaProjects/fitlink/graphify-out/merged-graph.json
```

The merge is a searchable index across both repos, **not** a connected call
graph — no edges cross the HTTP boundary, so `path "<frontend>" "<backend>"`
always fails. Grep the URL string to trace a call across it.

Rebuild after changing code, then re-merge:
```bash
graphify update /Users/deeebb/IdeaProjects/fitlink
graphify update /Users/deeebb/fitlink--frontend
cd /Users/deeebb/IdeaProjects/fitlink && graphify merge-graphs \
  graphify-out/graph.json /Users/deeebb/fitlink--frontend/graphify-out/graph.json
```
Never merge into `graphify-out/graph.json` — the next `update` overwrites it.

There are also persistent memory notes at
`~/.claude/projects/-Users-deeebb-IdeaProjects-fitlink/memory/`, indexed by
`MEMORY.md`. They load automatically. If one contradicts this document, this
document is newer — but verify against the code before trusting either.
