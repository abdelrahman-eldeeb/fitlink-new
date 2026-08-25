# FitLink — Handoff

Rewritten **2026-08-25**. Purpose: let a fresh session get productive without
re-deriving the codebase. Supersedes the 2026-08-02 version.

> **Read this first, then `graphify query "<your question>"`.** The knowledge
> graph is faster than grep for "where does X live". See §9.

---

## 1. The setup

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend` — Spring Boot 3.4.1, Java 21, Maven |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend` — React 18 + TS + Vite, Tailwind |
| **DB** | Postgres on **port 5434**, db `deeebb`, user `postgres` |
| **Schema** | `ddl-auto=validate` — **hand-run SQL only**, no Flyway/Liquibase. Files in `src/main/resources/db/`, named `phase_*.sql`. Column reference: [SCHEMA.md](SCHEMA.md) |
| **Secrets** | `src/main/resources/application-local.properties`, gitignored, **required to boot**. Env vars override it. |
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

**Nothing is committed.** ~113 changed/untracked files sit on top of `ebcabfa`.
That includes several sessions of work, not just the most recent — if the user
asks for a commit, expect to have to split it sensibly.

### Migrations applied to the local DB

Everything through `phase_aj` has been run locally. **These are not applied
anywhere else** — a fresh environment needs them in order:

| File | What it adds |
|---|---|
| `phase_ah_dispute_partial_refund.sql` | `disputes.paid_amount / refund_percentage / refund_amount` |
| `phase_ai_qr_credentials.sql` | `platform_account`, `qr_credentials`, `qr_scan_events`; settlement columns on `payments` and `client_memberships` |
| `phase_aj_auth_sessions.sql` | `auth_sessions` |

`phase_ai` also needs a new secret: `fitlink.qr.signing-key`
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
- CSRF stays disabled and that is correct: header auth + `STATELESS`, no cookie
  to ride. **Revisit in the same commit if auth ever moves to cookies.**
- Frontend: token in `localStorage` (`fitlink_session_token`), attached by
  `api/client.ts`; any 401 clears the session app-wide. Boot calls
  `/api/auth/me`, not a cached id. Google sign-in needs the extra
  `/api/auth/google/session` call to get a token.

---

## 4. Gotchas that will cost you time

- **Unmapped URLs return 500, not 404.** `GlobalExceptionHandler` has a catch-all
  that swallows Spring's no-handler exception. A 500 on a new endpoint usually
  means the running app has not reloaded — there is **no devtools**, so restart
  after backend changes.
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
3. **All rate limiting is in-memory and per-instance.** Two backend instances
   each allow the full quota; a restart forgets everything. Redis is the fix.

---

## 6. Genuinely open, by priority

| | Item | Why it matters |
|---|---|---|
| 1 | **Ownership for the long tail** — ~25 path variables used by one or two endpoints each (session note, workout template, grocery list, notification) | Same shape as the closed gaps, much smaller blast radius. The mechanism exists; each is one query + one line in `OwnershipGuard`. |
| 2 | **TLS is not enforced by the app** | Dev runs on plain HTTP. Tokens are kept out of URLs so logs stay clean, but transport must terminate TLS + HSTS in deployment. |
| 3 | **Dispute refund amount for classes** | `redeem` credits `classSchedule.priceEgp` (list) while the reversal takes the promo-adjusted `amountDue`. The platform eats the difference. Fixing changes what clients receive — **user's call**. |
| 4 | **No token rotation on privilege change; 30-day sessions, no refresh split** | |
| 5 | **Paymob and Google Calendar are simulated** | No real SDK call anywhere. |
| 6 | **Test coverage is effectively zero** | 5 test files exist. Everything in §3 was verified by driving a live instance, not by tests. |

---

## 7. How this work was verified

No test suite, so: boot a second instance on 8081, drive it with `curl`/Python
over the real HTTP API, and assert against the database. For the frontend, drive
the real UI in the browser preview.

**If you seed or mutate dev data, snapshot first and restore after** — and write
the snapshot to a path you will not overwrite on the next round (see §5.2 for
what happens otherwise). Check for residue at the end: `auth_sessions`,
`qr_credentials`, `qr_scan_events`, unused `password_reset_tokens`, and any
balances you moved.

Decoding a QR in a test needs the real library:
```bash
java -cp "$(cat cp.txt)" DecodeQr.java pass.png   # ZXing, see the QR test notes
```

---

## 8. Where the code lives

| Concern | Package |
|---|---|
| Auth, sessions, ownership | `com.example.fitlink.auth` — `service/AuthSessionService`, `web/TokenAuthenticationFilter`, `web/OwnershipGuard`, `repository/AccessLinkRepository` |
| QR credentials | `com.example.fitlink.qr` — `service/QrTokenService` (crypto), `QrCredentialService` (issue/verify), `QrSettlementService` (what a scan does), `QrVerificationService` (orchestration) |
| Money | `com.example.fitlink.payment` — `PaymentServiceImpl`, `EarningsCreditService`, `CashPaymentService` |
| Platform escrow | `com.example.fitlink.platform` |
| Security config | `common/config/SecurityConfig`, `common/config/WebMvcConfig` |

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
