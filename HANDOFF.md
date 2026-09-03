# FitLink — Handoff

Rewritten **2026-08-25**, restructured **2026-09-02** when the security brief
was finished, and again later that day when the frontend was finally checked
against the role policy (§6s–§6t) and CI was set up. **§0.2a was added last,
on 2026-09-02**, after an audit of everything the brief did not cover. Purpose:
let a fresh session get productive without re-deriving the codebase.

> **Read §0 and §0.4, then stop and `graphify query "<your question>"`.** The
> rest of this file is reference — read the section your task points at, not the
> whole thing. The knowledge graph is faster than grep for "where does X live";
> see §9.

---

## 0. Where this project actually is

A fitness marketplace (clients / coaches / gyms / admin), Alexandria-only, EGP.
Two repos: a Spring Boot backend and a React frontend (§1).

**The 54-section security-hardening brief is finished — all eight phases.**
There is no "next task" waiting in it. There *is* a next task waiting outside
it: an audit on 2026-09-02 read the packages the brief never opened and found
eleven live defects, three of them exploitable by an ordinary authenticated
client. They are §0.2a. **The nine that were defects are fixed — §6u, §6v, §6w
and §6x. The two that were programmes (10, tests; 11, pagination) are dented,
not closed — §6y is what changed and what did not. A second sweep afterwards
found three more, §0.2b; **all three are now fixed — §6z**, including the one
that was a first-deploy problem rather than a backlog item (no timezone was set
anywhere). A third sweep on 2026-09-03 asked what is built but unreachable and
found three more, §0.2c — **all three now fixed, §6aa**, which also shipped the
first UI the Strava integration has ever had. The 360 tour remains blocked on
file storage.** What each phase closed is §6b–§6t; the
honest summary of what is *verified* versus merely *modelled* is
[SECURITY_REVIEW.md](SECURITY_REVIEW.md), which is the single best thing to read
before touching anything security-shaped.

| Phase | State |
|---|---|
| 1 — critical vulnerabilities | Done (§6b–§6f) |
| 2 — authorization architecture | Done (§6g), and its verification debt is closed for role (§6s) but not for ownership (§0.2) |
| 3 — production blockers | Done (§6h) |
| 4 — money | Done (§6i), including §19 idempotency (§6q) |
| 5 — QR | Done (§6j) |
| 6 — files, tour, SSRF | Done (§6k) except malware scanning, which needs R2 |
| 7 — observability | Done (§6l) |
| 8 — provider abstractions | Done (§6r) — seams and mocks; no vendor integrated, which was the ask |

Off the phase list: an **integration suite** now exists (§6m), and the
frontend's whole call surface is now checked against the role policy on every
build (§6s). What they turned up, counted honestly:

| Found | Where |
|---|---|
| 3 concurrency races | the integration suite (§6m, §6n) |
| 7 role rules naming the wrong party | 2 by opening a screen (§6p), 5 by the call-surface test (§6s) |
| 9 calls refused for something a role rule could not fix | §6t — three root causes, not nine |

The 9 collapse to three: one missing relationship (a coach's employing gym,
which cost six screens), an inquiry whose guards pointed the opposite way to
its own entity, and a button that reported its own presser. Counting symptoms
rather than causes is how "nine defects" would have been the wrong number.

Two shapes are worth carrying into anything you touch here:

- **A rule existing is not a rule being correct.** `RolePolicyCoverageTest`
  asserted every endpoint had one, and stayed green while seven named the
  wrong party. What settles it is the caller, which lives in the other repo —
  §6s is how it was brought here.
- **Two guards that each refuse a different role add up to an endpoint
  reachable by nobody.** Two of these were that — `POST` on
  `/api/health-metrics/*/annotations` and on `/api/coaches/*/inquiries`: not a
  screen refused, an endpoint no account in the system could call. Nothing adds
  the two refusals together, so nothing noticed. Its close cousin is an endpoint
  reachable by the *wrong* party, which is what `PATCH /api/inquiries/*/respond`
  was — both layers agreed, and both were wrong the same way.

### Where to start, by what you are doing

| Doing | Read |
|---|---|
| Anything at all | §0.4 traps, §1 setup |
| Fixing a bug rather than adding a feature | **§0.2a** (9 of 11 fixed), **§0.2b** (3, all fixed — §6z), **§0.2c** (3, all fixed — §6aa) |
| **Deciding what to build next** | **§0.2d**'s closing note — a sweep run specifically to answer it. Short version: file storage, then the tour |
| Touching Strava, My Runs or sessions | **§6aa** |
| Touching booking creation, credit or promo codes | §0.2a 1–5 **first** — each of those paths has a known defect in it |
| Deploying for the first time | §0.3 **first** — there is a required staging step — and **§6z A**, because the deployment must now set `TZ` or the instance refuses to boot |
| Wiring Paymob | [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md), then §6r |
| Wiring email, SMS or file storage | §6r, then `com.example.fitlink.provider` |
| Touching money, escrow or refunds | §3a, §6i, §6n, and §0.2a 2 — balances are not lock-protected |
| Touching bookings, slots or purchases | §6m, §6n, §6o |
| Adding an endpoint | §6g, §0.4 — it 403s until you add a role rule, and 404s until ownership admits the caller |
| Changing what a screen calls | §6s — regenerate the call surface, or CI fails |
| Anything authorization-shaped | §6s, §6t, then [AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md) |
| A schema change | §2 "Provisioning a fresh database" |
| Security review or audit | [SECURITY_REVIEW.md](SECURITY_REVIEW.md) |

---

## 0.1 State as of 2026-09-02 — read before you run anything

**Both repos are committed, clean and pushed.** They are two branches of one
GitHub repository (`abdelrahman-eldeeb/fitlink`), not two repositories —
`backend` and `frontend` — so a push goes to the same remote from either
working copy.

| Repo | Branch | Head |
|---|---|---|
| backend | `backend` | the §6s/§6t authorization work |
| frontend | `frontend` | the call-surface extractor, and the coach's dispute button removed |

Heads are deliberately described rather than named: a pinned SHA in this table
is wrong the first time anyone commits, and `git log --oneline -1` is right
every time.

**Tests: 386 unit + 61 integration, 0 failures.** The audit accounts for 29 of
the integration tests and 54 of the unit tests — §6u through §6aa.

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw test          # ~10s, no database
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -Pit verify   # adds the 32 ITs
```

**There is CI now** — three workflows, all green as of 2026-09-02, and this
repository had none before that day:

| Branch | Workflow | What it asks |
|---|---|---|
| `backend` | `build.yml` | `unit` (JDK only) and `integration` (Postgres 18 service) |
| `frontend` | `build.yml` | does it compile — `npm run build` is `tsc && vite build` |
| `frontend` | `call-surface.yml` | is the snapshot the backend tests against still current (§6s) |

The integration job brings up the service, loads the baseline into it and points
the suite there with `SPRING_DATASOURCE_URL`. An environment variable outranks a
classpath properties file, which is why `application-it.properties` can keep
naming the local port 5434 without knowing CI exists. The catalog is still
called `fitlink_it`, because `IntegrationTestBase` refuses anything else.

Because the two branches check each other, **push `backend` before `frontend`**
when a change touches both — the other order leaves the call-surface job
comparing against a snapshot that has not landed.

A green *frontend* build is a weak signal: no tests exist, `noUnusedLocals` is
off so dead code compiles, and nothing renders a component. The checks with
teeth for those screens are on the backend branch.

`gh` is authenticated as `abdelrahman-eldeeb` on this machine, so
`gh run list` and `gh run view <id> --log` work directly. The repository is
private, so nothing about it is readable without that.

`./mvnw test` needs no database and that property is worth protecting: Surefire
does not match `*IT.java`, and Failsafe exists only inside the `it` profile. It
also needs no `application-local.properties` — that import is `optional:`, and
the CI unit job is the standing proof, since a fresh checkout never has the
file.

**Two databases on the local Postgres (port 5434, user `postgres`):**

| Database | What it is | Migrations |
|---|---|---|
| `deeebb` | the dev database, has real data | through `phase_aq` |
| `fitlink_it` | throwaway, for the integration suite | through `phase_aq` |

`fitlink_it` already exists on this machine. A fresh checkout provisions it
once — Docker is not running here, so there is no Testcontainers:

```bash
PGPASSWORD=<local pw> createdb -h localhost -p 5434 -U postgres fitlink_it
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d fitlink_it \
    -v ON_ERROR_STOP=1 -f src/main/resources/db/baseline_2026_08_30.sql
```

The suite truncates every table between tests, so it never needs recreating —
and it **refuses to run against any database not called `fitlink_it`**, because
truncating 80 tables in `deeebb` by accident is a bad afternoon.

**`phase_aq` was applied to both databases on 2026-09-03** — 82 foreign-key
indexes, no schema change beyond that (§6z B). The baseline was hand-patched to
carry it and re-verified the way §2 asks: restored into an empty database and
diffed against the phase-built one. Both hold 277 indexes and 702 columns
across 80 tables, and the two lists are byte-identical — the four cosmetic
CHECK-constraint differences noted below are in constraint text, which this
diff does not cover and `phase_aq` does not touch.

**Four migrations were applied to `deeebb` on 2026-09-02** — `phase_am`
(package delivery mode), `phase_an` (idempotency keys), `phase_ao` (provider
events) and `phase_ap` (promo redemption limits, §6u). Any *other* environment
still needs them. The baseline carries all four; `phase_ap` was hand-patched
into it rather than regenerated, because a fresh `pg_dump` rewrites 500-odd
unrelated lines of CHECK-constraint spelling and buries a two-column change.

Re-verified the way §2 asks: the baseline was restored into an empty database
and diffed against the phase-built one. The promo tables match exactly.

> **Correction to what this paragraph used to claim.** It said the two were
> "columns, indexes and constraints identical". They are not quite — there are
> **four pre-existing cosmetic differences**, none of them from `phase_ap`: one
> column ordering in `coach_packages`, and three CHECK constraints in
> `coach_packages`, `idempotency_keys` and `provider_events` that Postgres
> stores as different-but-equivalent expression trees depending on whether they
> were parsed from the phase file's spelling or the baseline's. Semantically
> identical, cosmetically not, and worth knowing before someone diffs the two
> and thinks the schema has drifted.

**Test accounts left in `deeebb`** by the UI verification in §6p. Additive,
easy to spot, delete when they stop being useful:

| | |
|---|---|
| coach | `delivery-verify-coach@example.test` (user 44, coach_profile 6, approved by hand) |
| client | `delivery-verify-client@example.test` (user 45, client_profile 12) |
| data | coach_packages 7 and 8, client_packages 5 and 6, slots 499/500, bookings 20/21, and two `provider_events` rows from a live webhook check |

Both passwords are `VerifyPass123!`.

---

## 0.2 What is genuinely open

Nothing here is half-finished; these are things not started, in rough order of
what would bite first.

1. **Ownership has no equivalent of §6s.** The nine calls that test could see
   but not settle are fixed (§6t), and finding them took reading every one by
   hand. `FrontendCallSurfaceTest` stops at role by design; nothing walks the
   frontend's calls through `OwnershipGuard` the way it walks them through
   `RolePolicy`. The obstacle is that ownership needs a database and a
   relationship, so the equivalent belongs in the integration suite — which is
   where `OwnershipRelationshipIT` now puts the individual rules, one at a
   time, rather than the whole surface at once.
2. **No payment provider.** The seam is built and the webhook is proven against
   a mock (§6r); no money has ever moved.
   [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md) §4 names
   the two decisions to make deliberately rather than discover.
3. **No file storage.** Certificates and ID documents are client-supplied URL
   strings; admin review approves a link, not a file. Malware scanning is
   impossible until R2 exists. `StorageProvider` is the seam;
   [FILE_SECURITY.md](FILE_SECURITY.md) §4 is the design.
4. **Password reset cannot complete**, by design (§6d) and now one
   `EmailProvider` implementation away (§6r).
5. **Rate limiting is in-memory and per-instance.** Correct on one instance,
   worthless on two. Needs Redis before scaling out.
6. **Four tables grow unbounded.** `idempotency_keys` and `provider_events`
   (both have a `created_at` index ready), plus `notifications` and
   `qr_scan_events`, which §0.2d added to the list. `auth_sessions` and
   `oauth_states` were on it and are now swept (§6aa) — `AuthSessionSweeper` is
   the nineteen-line pattern to copy. Note `qr_scan_events` is an audit trail
   and may deserve keeping; decide it rather than defaulting to it.
7. **The audit trail is log lines**, not rows — durable once a deployment ships
   logs somewhere retained, but with no table and no tamper-evidence.
8. **§5's debt is still live**: destroyed dev password hashes, duplicated rate
   limiters.


---

## 0.2a Defects found by audit, 2026-09-02 — 9 of 11 fixed

§0.2 is work *not started*. This section is different: it is a list of things
that are **wrong in code that already shipped**, found by reading the packages
the eight-phase security brief never looked at. The brief hardened the
perimeter — who may call what, and whether money is conserved once it is
inside the ledger. It did not ask **where the numbers come from** or **what two
requests do to the same row at the same time outside the paths it happened to
lock.** That is where all of this lives.

Every item below was found by reading the code, and is cited to the line.
**None was reproduced by running an exploit or a race**, and that distinction
is the same one [SECURITY_REVIEW.md](SECURITY_REVIEW.md) draws — treat these as
*read and traced*, not as *demonstrated*. Where a claim rests on the absence of
something (no lock, no constraint, no annotation), the absence was checked
directly.

Ordered by what would cost most if it went to production unchanged.

**Five are fixed, all on 2026-09-02: the three an ordinary authenticated
client could exploit (§6u) and the two lost-update races on the balance ledger
(§6v).** They are left in place below rather than deleted, because the
description of a defect is the only thing that explains why the code guards
against it; each now says what closed it. Findings 6–11 are untouched.

> **Finding 2 was upgraded from *traced* to *reproduced* along the way.** The
> preamble above says nothing here was demonstrated. That is no longer true of
> 2: `BalanceLostUpdateIT` shows a coach owed 400.00 receiving 200.00 against
> the unfixed code. The rest of the open findings are still read-and-traced.

| # | State |
|---|---|
| 1 booking price | **Fixed** — §6u |
| 2 balances unlocked | **Fixed** — §6v |
| 3 credit double-spend | **Fixed** — §6u |
| 4 loyalty points | **Fixed** — §6v |
| 5 promo redemption | **Fixed** — §6u, migration `phase_ap` |
| 6 no bean validation | **Fixed** — §6x |
| 7 409 for bad input | **Fixed** — §6x |
| 8 scheduler lock | **Fixed** — §6w, without needing Redis |
| 9 auto-completion stall | **Fixed** — §6w |
| 10 perimeter-only tests | Open, dented — §6y. 14 of 33 packages, was 10 |
| 11 no pagination | Open, dented — §6y. The three that grow forever are bounded |

### 1. A client sets the price they pay for a booking — FIXED (§6u)

**`booking/dto/BookingDtos.java:55`, `booking/service/BookingServiceImpl.java:156,235,252`.**

`CreateBookingRequest` carries a `price` field, and the server never checks it
against anything. That number becomes `booking.price`, which is what
`recordSessionPayment` splits between the coach and the gym, and what
`BookingServiceImpl:252` subtracts from the client's credit balance. An
authenticated client posting `{"price": 1}` books a 500 EGP session for 1 EGP;
posting a negative price *credits* them, because line 252 subtracts it.

The authoritative price exists and is one call away: `SessionPricingResolver`
resolves the coach's own `CoachSessionPricing.priceEgp`, falling back to their
gym's. `BookingServiceImpl` simply never consults it.

What makes this an oversight rather than a decision is that **booking is the
only purchase path that behaves this way.** Every sibling reads the price off
the server-side entity:

| Path | Price comes from |
|---|---|
| package purchase | `ClientPackageServiceImpl:104` — `coachPackage.getPrice()` |
| membership purchase | `ClientMembershipServiceImpl:88` — `tier.getPrice()` |
| class registration | `ClassRegistrationServiceImpl:134` — `classSchedule.getPriceEgp()` |
| **booking** | **`request.price()`** |

It also bites without an attacker. The frontend looks the price up and echoes
it back, and `ConfirmBooking.tsx:183` sends `price: price ?? 0` — so a failed
or slow price lookup books the session **free**, silently, with the coach paid
nothing. And an omitted `price` on the credit path is an NPE at line 156
(`compareTo(null)`), which the catch-all turns into a 500.

Fix: resolve the price server-side from the slot's coach and delivery mode, and
either drop the request field or accept it only as a client-side estimate to
compare against and reject on mismatch.

### 2. Coach, gym and client credit balances have no lost-update protection — FIXED (§6v)

**`payment/service/EarningsCreditService.java:53–82`, and ~20 further
`setCreditBalance` sites across `penalty`, `booking`, `schedule`.**

`creditCoach`, `creditGym`, `debitCoach` and `debitGym` are each a plain
read-modify-write on an entity the *caller* loaded with `findById`. There is no
row lock and no `@Version` — the only `@Version` in the whole application is on
`QrCredential:136`. Two payments settling for the same coach at the same moment
both read the same starting balance and one credit is lost.

The sharpest evidence that this is a gap rather than a judgement call is in the
same file. `movePlatform` (line 111) takes `lockSingleton()` and its javadoc
says why: *"Without it the balance is a lost-update waiting to happen."* The
platform's balance got the lock. The coach's and the gym's — the two that hold
money somebody actually withdraws — did not.

**`EscrowReleaseConcurrencyIT` does not cover this, and it is worth being
precise about why.** It races eight releases of *one* payment, and the lock
that makes it pass is `findByBookingIdForUpdate` on the **payment row**. Two
*different* payments crediting the same coach never touch the same payment row,
so nothing serialises them. The suite proves the money is conserved per
payment; nothing proves it is conserved per balance.

### 3. Paying for a booking with credit is a double-spend — FIXED (§6u)

**`booking/service/BookingServiceImpl.java:70, 156, 252`.**

The client is loaded at line 70 with a plain `findById`. Sufficiency is checked
at 156, the balance is decremented at 252, and the only lock taken in between
is `findByIdForUpdate` on the **slot** (line 84). Two concurrent credit-paid
bookings of *two different slots* by the same client take two different slot
locks, both read the same balance, and both pass the check. A client with 100
EGP books two 100 EGP sessions and ends at 0 rather than −100.

`ClientProfileRepository.findByIdForUpdate` **already exists** and
`ClientMembershipServiceImpl:53` already uses it against exactly this shape,
with the comment *"both slip through."* Booking did not get the same
treatment. One-line fix.

### 4. Loyalty points have the same shape, twice — FIXED (§6v)

**`loyalty/service/LoyaltyPerkServiceImpl.java:107–130`.**

`redeem` reads `client.getLoyaltyPoints()`, compares it to the perk's cost, and
writes the difference back — no lock, so two concurrent redemptions of a
500-point perk by a client holding 500 points both succeed. Points buy real
perks, so this is money-shaped even though it is not in the money package.

The perk's own `redemptionLimit` (line 113) is the same check-then-act:
`countByPerkId` then insert, with nothing in the schema to catch the loser.

Separately and latent: `LoyaltyPointsServiceImpl.awardForGymEntry` (line 58) is
the only one of the five award methods with **no `@Transactional`**. It is not
biting today — its single caller, `QrSettlementService.settleMembershipEntry`,
runs inside `settle`'s transaction — but `award()` reads `client.getUser()`, a
lazy association, so the first caller that reaches it outside a transaction
gets a `LazyInitializationException`. That is the §4 trap, pre-loaded.

### 5. A single-use promo code can be redeemed twice — FIXED (§6u)

**`promo/service/PromoRedemptionServiceImpl.java:117`, and the schema at
`baseline_2026_08_30.sql:2338`.**

`checkEligible` guards `singleUse` with `existsByPromoCodeId(...)` and then
`redeem` inserts. `promo_code_redemptions` has a primary key and two foreign
keys and **no unique constraint of any kind**, so nothing catches the loser of
that race. This is precisely the pattern the integration suite was built to
find — `DuplicatePurchaseConcurrencyIT` is the same bug in a different table —
and promo codes were never put through it.

Two further gaps in the same file, both by omission rather than by race:

- **There is no redemption cap and no per-client cap.** `PromoCode` has
  `singleUse` and nothing else. A code that is not single-use can be redeemed
  by the same client on every booking they ever make, forever, until somebody
  notices and deactivates it.
- `singleUse` means *once across the whole platform*, not *once per client* —
  `existsByPromoCodeId` takes no client argument. For a `CLIENT`-scoped welcome
  code that is fine, because the scope check pins the owner. For any other
  scope it is probably not what "single use" was meant to mean.

*(Checked and cleared: the obvious NPE — a `COACH`-scoped code with a null
coach — cannot happen. `chk_promo_codes_scope_fields` in the schema requires
the matching column for every scope. The schema is doing real work here; it is
only redemption uniqueness that is missing.)*

### 6. Nothing validates a request body — FIXED (§6x)

**109 `@RequestBody` parameters. Zero `@Valid`. Zero constraint annotations
anywhere in `src/main/java`.**

`spring-boot-starter-validation` **is a declared dependency** (`pom.xml:55`)
and is used by nothing. Validation is instead hand-written per method, which
means it is as complete as whoever wrote that method remembered to make it —
`HealthMetricServiceImpl:45` checks that weight and height are present, and
nothing anywhere checks that weight is a plausible number. `GlobalExceptionHandler`
has no `MethodArgumentNotValidException` handler, which is consistent: nothing
has ever thrown one.

This is the common root of finding 1's NPE and of most of what an input-fuzzing
pass would turn up. The starter being already on the classpath makes the fix
purely additive.

### 7. Malformed input answers 409, not 400 — FIXED (§6x)

**31 sites**, e.g. `HealthMetricServiceImpl:45`, `RegistrationValidator:64,68`,
`CoachPackageServiceImpl:111,114`, `SpecialtyServiceImpl:41`.

`ConflictException` maps to HTTP 409, and these throw it for *"weightKg and
heightCm are required"* and the like. A client cannot distinguish "you sent
nothing" from "that slot is already taken" — both arrive as 409 — so no caller
can retry correctly, and the frontend cannot tell the user which of the two
happened. A `BadRequestException` → 400 already has a home in the handler
(`IllegalArgumentException` maps there); these sites just need to use it.

### 8. Eight schedulers, no distributed lock — FIXED (§6w)

**`FitlinkApplication:8` plus eight `@Scheduled(fixedRate = …)` components.**

> **Correction:** this section originally said *nine*. There are eight —
> `grep -rn "@Scheduled" src/main/java | wc -l` says so. Counted from a
> half-remembered list rather than the grep that produced every other number in
> this audit, which is exactly the mistake §0 warns about two sections earlier.

Every one runs on every instance. On two instances, cash payments auto-confirm
twice, suspensions lift twice, bookings auto-complete twice. Several are
idempotent by construction and survive it; `CashPaymentAutoConfirmScheduler`
and `BookingAutoCompletionScheduler` reach the money paths, and combined with
finding 2 that is where a doubled run stops being harmless.

This is the same shape as the per-instance rate limiter already named in §0.2.5
and §5.3. It turned out **not** to need the same answer: a Postgres advisory
lock closed it in one class with no new infrastructure and no migration (§6w).
The rate limiter still wants Redis, because it needs shared *counters* rather
than shared *exclusion*, and Postgres gives the second away for free.

### 9. One bad booking stalls auto-completion for everybody — FIXED (§6w)

**`booking/service/BookingAutoCompletionScheduler.java:31–35`.**

The loop calls `bookingService.completeBooking(...)` with no try/catch. One
booking that throws — a status changed underneath it, a settlement that cannot
resolve — aborts the run, and because the sweep re-selects the same overdue
rows every five minutes, it aborts **every** subsequent run at the same row.
Auto-completion stops permanently for every booking behind it, and the only
symptom is a stack trace every five minutes.

Its sibling `ClassAttendanceAutoCompletionScheduler:41–52` has exactly this
guard, with a comment spelling out the reason: *"doesn't abort the run and
strand every candidate behind it until someone notices."* The lesson was
learned once and applied to one of the two files. Copy it across.

### 10. The tests are all perimeter — DENTED (§6y), still open

**38 test classes. Every one of them is auth, ownership, money, QR, or
concurrency.**

The 340 unit + 32 integration figure in §0.1 is real, and it is worth knowing
what it is 340 tests *of*. Ten of the 33 packages have any test at all. These
have none:

`nutrition` (45 files — the largest package in the app), `rating` (25),
`workout` (24), `gym` (24), `pkg` (22), `schedule` (15), `sessiontype` (14),
`promo` (14), `reporting` (12), `admin` (12), `membership` (11), `loyalty` (9),
`health` (16), `invitation`, `inquiry`, `classissue`, `specialty`, `referral`,
`portfolio`, `appeal`, `reschedule`, `workinghours`, `certification`.

Nothing tests that a booking can be made, a package bought, a class scheduled,
a rating submitted, or a diet plan written. The perimeter is well defended and
nobody has checked the building is standing up. Note that findings 4 and 5 are
both in packages on that list, and both are the *same bug* the tested packages
already have a suite for — which is the argument for the list mattering.

### 11. No pagination anywhere — DENTED (§6y), still open

56 controllers, 4 references to `Pageable` in the whole application. Every list
endpoint returns the full result set. Fine at current data volumes and not fine
later; worth knowing before the first real dataset rather than after.

### If you only fix some of these

~~1, 3 and 5 are exploitable by an ordinary authenticated client today and are
small, local fixes.~~ **Done — §6u.** ~~2 is the largest and needs a decision (row lock versus
`@Version` versus a real ledger table) rather than a patch.~~ **Done — §6v, and
the answer was neither: a delta for plain movement, a row lock only where the
new balance depends on the old.** ~~9 is five lines.~~ **Done — §6w, and it was
five lines.**
~~6 and 7 are broad but mechanical and are what remains worth doing.~~ **Done —
§6x.** ~~8 is already inside the Redis decision in §0.2.5.~~ **Done — §6w, and it
did not need Redis after all.** 10 and 11 are programmes of work rather than
fixes, and are now dented rather than closed — §6y says exactly how far.

Nothing in this list touches the 360 tour.


---

## 0.2b A second sweep, 2026-09-02 — three more, **all three fixed 2026-09-03 (§6z)**

§0.2a came from reading the packages the security brief never opened. This came
from asking a different question afterwards: not *what does this code do wrong*
but *what does it never say at all*. Three things, in order of when they bite.

Same honesty rule as §0.2a: each was found by reading and confirmed by a command
named below. **All three were fixed on 2026-09-03 — the work, the measurements
and what each fix does *not* buy are §6z.** The diagnosis below is kept as
written, in the present tense it was written in, because it records why each one
mattered; the counts in it (150, 82, three `JOIN FETCH`es) are what was true
before the fix, not now.

### A. Nothing anywhere sets a timezone — this bites on the first deploy

**150 `LocalDateTime.now()` / `LocalDate.now()` calls. 105
`timestamp without time zone` columns. Zero references to `ZoneId`,
`spring.jackson.time-zone`, `hibernate.jdbc.time_zone`, or a `TZ` in any
properties file, workflow or deployment descriptor.**

```bash
grep -rn "LocalDateTime.now()\|LocalDate.now()" src/main/java | wc -l   # 150
grep -rn "time-zone\|timezone" src/main/resources/*.properties          # nothing
```

The system is internally consistent *as long as the JVM's default zone never
changes*. That is the whole problem — nothing states what it should be, so
nothing can be wrong until it silently is:

- **Deploying to a UTC host** — which is the default nearly everywhere — moves
  every "now" 2 or 3 hours relative to the times already in `deeebb`. A booking
  stored as 18:00 stays 18:00, but "is it within two hours of now" is suddenly
  answered in a different zone. Penalty windows, the 4-hour reminder, the
  30-minute auto-completion cutoff, QR expiry and the cash-confirm window all
  compare a stored `LocalDateTime` against `now()`.
- **Egypt observes DST again** (reintroduced 2023, late April to late October).
  Twice a year one local hour does not exist and one happens twice. A slot in
  that hour is unbookable or double-bookable, and a "two hours before" window
  is three hours or one.
- **Two instances in different zones** disagree about every one of the above,
  and now that §6w means only one of them runs each scheduled job, *which*
  instance wins decides what the cutoff was.

`ProductionSafetyCheck` refuses to boot on five misconfigurations and does not
check this one, which makes it the obvious place to put the guard.

**This belongs with §0.3's "before the first deployment" note, not on a backlog.**
The cheap fix is to pin the zone explicitly (`TZ=Africa/Cairo` plus
`spring.jackson.time-zone`, or move to `Instant`/`timestamptz` for anything
compared against `now()`) and to have `ProductionSafetyCheck` refuse to start
without it. Pinning is a one-line change; the `timestamptz` migration is not,
and is the better answer if this ever serves a second city.

### B. Half the foreign keys have no index

**82 of 159 single-column foreign keys are unindexed.** Postgres indexes a
primary key automatically and a foreign key never.

```sql
SELECT count(*) FROM pg_constraint c
WHERE c.contype='f' AND array_length(c.conkey,1)=1
AND NOT EXISTS (SELECT 1 FROM pg_index i
                WHERE i.indrelid=c.conrelid AND i.indkey[0]=c.conkey[1]);   -- 82
```

Not theoretical, and not only a delete-time cost. `coach_ratings.coach_profile_id`
is unindexed, and it is how a coach's ratings are listed on their public profile:

```
EXPLAIN SELECT * FROM coach_ratings WHERE coach_profile_id = 1;
  Seq Scan on coach_ratings  (cost=0.00..11.50 rows=1 width=604)
```

93 queries in `src/main/java` filter on one of these columns. Others on the
list are `client_packages.client_profile_id`, `client_memberships.client_profile_id`,
`coach_packages.coach_profile_id`, `coach_inquiries.coach_profile_id` — every
one of them a "list mine" screen.

Cheap to fix and safe: one migration of `CREATE INDEX` statements, no code
change. Worth doing before the data arrives rather than after, because the
symptom is a gradual slowdown nobody can date.

### C. Every list endpoint is an N+1

`BookingServiceImpl.toResponse` walks `getClient()`, `getCoach()`,
`getAvailabilitySlot()` and `getAffiliatedGym()` — four lazy associations, per
row. The whole application contains **three** `JOIN FETCH`es and no
`hibernate.default_batch_fetch_size`, so a list of N bookings is N×4 extra
queries.

§6y's page size of 200 caps the blast radius at roughly 800 queries per request
rather than unbounded, which is why it is worth doing first — but capping a bad
query is not fixing it. The fix is a `default_batch_fetch_size` (one line,
turns N queries into N/size) or `@EntityGraph` on the list queries (exact, more
work). The one-line version is the right first move.

> These three compound with each other and with §0.2a 11 in a specific way
> worth naming: an unindexed FK makes each of the N+1's queries a sequential
> scan, on an endpoint that used to return every row. Any one of them alone is
> survivable. Together they are why the first busy week would be the one that
> hurts.

### Confirmed still open, not new

- **§5.1 — three rate limiters.** `common/util/RateLimiter`,
  `qr/service/QrRateLimiter` and `auth/service/LoginRateLimiter` all still
  exist. Unchanged since it was written down.
- **§0.2.6 — `idempotency_keys` and `provider_events` still grow unbounded.**
  Nothing sweeps either; `IdempotencyService`'s own javadoc says so.
- **The frontend still has no tests of any kind.** Unchanged.

### What was checked and found clean

Worth recording so nobody re-checks: `spring.jpa.open-in-view=false` is set
(non-default, and correct — it is what stops lazy loading silently working
outside a transaction). No entity uses Lombok `@Data`, `@EqualsAndHashCode` or
`@ToString`, so none of the usual JPA identity and lazy-toString traps apply.
No credentials, tokens or email addresses are written to the log. Money
arithmetic is `BigDecimal` throughout with a consistent `HALF_UP` at scale 2,
and the split is computed as "one side rounded, the other takes the remainder",
so it cannot drift.

---

### How to fix these — the work order that was carried out

**This was executed on 2026-09-03 and the result is §6z.** It is kept because it
is the reasoning behind the three fixes and it names traps that will apply again
to the next migration. Where §6z and this section disagree, §6z is what actually
happened — notably: the N+1 turned out to walk seven associations per row rather
than four, and `phase_aq`'s `EXPLAIN` proof had to be built at a realistic row
count, because on `coach_ratings`' actual four rows Postgres correctly prefers a
sequential scan whether the index exists or not.

**Do them in the order A, C, B.** A is deployment-blocking and small; C is one
line and makes B's benefit visible; B is the largest diff and the least urgent.
They do not conflict — A touches properties and one config class, C touches one
property, B is a migration.

Next migration letter is **`phase_aq`** (`phase_ap` was §6u's promo limits).

---

#### A. Pin the timezone

**The fact that decides the fix:** this machine runs `Africa/Cairo` (EEST,
+0300) and the local Postgres has `TimeZone = Africa/Cairo`. **Every row already
in `deeebb` is Cairo local time.** So pinning to `Africa/Cairo` preserves what
the existing data means; anything else silently reinterprets it, and there is no
column to tell you it happened.

Recommended, in order of how much they buy:

1. **Pin the JVM zone** — `TZ=Africa/Cairo` in the deployment environment, and
   `spring.jackson.time-zone=Africa/Cairo` so serialized timestamps agree.
   Belongs in `application-prod.properties` and in whatever runs the container.
2. **Make `ProductionSafetyCheck` refuse to boot without it.** That class already
   refuses on five settings and is the established place for "this deployment is
   not safe" (§6h). Check `ZoneId.systemDefault()` against an expected value
   from configuration rather than hard-coding Cairo — a second city is the
   scenario this is protecting against.
3. **Add a test.** `ProductionSafetyCheckTest` already exists and covers the
   other five; follow its shape.

**What this does not fix**, and say so rather than implying otherwise: DST still
means one local hour a year does not exist and one happens twice, and a slot in
that hour is still ambiguous. Pinning makes the system *specified*, not
*timezone-correct*. The real answer is `timestamptz` and `Instant` for anything
compared against `now()`, which is a schema migration across 105 columns and is
only worth it if this ever serves a second city — decide deliberately, do not
drift into it.

**Verify:** boot under the `prod` profile with `TZ` unset and confirm it refuses;
set it and confirm it starts. `ProductionSafetyCheckTest` is the pattern.

---

#### C. Stop the N+1 — one line first

```properties
spring.jpa.properties.hibernate.default_batch_fetch_size=50
```

in `application.properties`. That turns "one query per row per association" into
"one query per 50 rows per association" — for a 200-row booking list, roughly
800 queries becomes roughly 16. No code change, no risk to correctness.

Then, only if a specific endpoint is still slow, add `@EntityGraph` or
`JOIN FETCH` to that query. Do not start there: the blanket setting fixes every
list at once and the targeted version is per-query work forever.

**Verify:** set `spring.jpa.show-sql=true` locally, `GET /api/bookings/client/{id}`
against a client with a few dozen bookings, and count the SQL lines before and
after. That count is the whole point, so put it in the commit message.

---

#### B. Index the foreign keys

Generate the list rather than typing it — it is 82 rows and will be wrong by
hand:

```sql
SELECT 'CREATE INDEX idx_' || c.conrelid::regclass || '_' || a.attname ||
       ' ON ' || c.conrelid::regclass || ' (' || a.attname || ');'
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
WHERE c.contype = 'f' AND array_length(c.conkey, 1) = 1
AND NOT EXISTS (SELECT 1 FROM pg_index i
                WHERE i.indrelid = c.conrelid AND i.indkey[0] = c.conkey[1])
ORDER BY 1;
```

Run it against `fitlink_it` (clean schema, no dev drift), paste the output into
`phase_aq_foreign_key_indexes.sql`, then follow §2's normal routine: apply to
`deeebb` and `fitlink_it`, hand-patch the baseline, and re-verify by restoring
the baseline into an empty database and diffing it against the phase-built one.

**Three things to know before you start:**

- **Hand-patch the baseline, do not regenerate it.** A fresh `pg_dump` rewrites
  ~500 unrelated lines of CHECK-constraint spelling and buries the change. §6u
  learned this; the four pre-existing cosmetic differences noted in §0.1 are the
  residue.
- **The CI table-count assertion is safe** — indexes do not change the count of
  80 tables.
- **Check the generated names against what exists.** Some tables already have an
  index on that column under a different name; the query above excludes those,
  but a name collision with an existing index on a *different* column would fail
  the migration. `\di` in `fitlink_it` if anything errors.

**Verify:** re-run the counting query and expect 0, then re-run the `EXPLAIN` in
§0.2b B and expect an Index Scan rather than a Seq Scan. Both belong in the
commit message — a performance change with no before-and-after in it is a claim,
not a result.

---

**One habit worth carrying over from §6u–§6y:** each of these gets a test that
was *made to fail first*. For A that is booting without the setting; for C it is
the query count; for B it is the `EXPLAIN`. §6w records what happens when a
revert check silently does not revert — it manufactures confidence, which is
worse than having no check at all.

---

## 0.2c A third sweep, 2026-09-03 — **all three fixed the same day (§6aa)**

§0.2a read the packages the brief never opened. §0.2b asked what the code never
says. This one asked a third question: **what exists on one side of the wire and
not the other?** — because two repos that are only checked against each other for
*role* can drift in every other direction silently.

Same honesty rule. Each finding names the command that found it. **All three
were fixed on 2026-09-03 — the work is §6aa**, including the session screen that
first landing left open. The
diagnosis below is kept in the tense it was written in. The clean results are
recorded too, because the expensive part of a sweep is re-deriving what somebody
already checked.

### What was checked and found clean

Recorded so nobody spends an afternoon on it again.

- **Every call the frontend makes hits a real endpoint.** All 292 distinct
  `(method, path)` pairs in `frontend-call-surface.json` resolve against the 320
  endpoints parsed out of the controllers. Zero dead calls. `FrontendCallSurfaceTest`
  checks *role*, not *existence*, and the frontend has no tests, so nothing in CI
  was asking this question — it happens to be clean anyway.
- **No endpoint takes an owner id nobody checks.** All 38 path variables used by
  controllers are either handled by `OwnershipGuard` (35 names), routed under
  `/api/admin/**` where the route rules close them (`appealId`, `issueId`,
  `promoCodeId`, `specialtyId`, and `publicId` on `QrAdminController`), or checked
  in the handler itself — `QrHolderController.image` compares
  `credential.getSubject().getId()` against the `{userId}` in the path. And
  `longTailAllowed` ends every branch in `false`, so a *known* name on an
  unlisted route is refused rather than inheriting somebody else's rule.
- **The §0.2a 1 defect has no siblings.** Every purchase path takes its price
  from the server: `promoRedemptionService.redeem(..., serverPrice)` in
  `BookingServiceImpl`, and package / membership / class already did. The
  request-body money fields that remain are admin setters (revenue share,
  appeal reversal) and owner-set catalogue prices, which is what they should be.
- **`X-Request-Id` is sanitised** — length-capped and character-allowlisted in
  `CorrelationIdFilter`, so §6l's log-injection call-out is closed, not just noted.

### 1. Two complete backend features have no user interface

```bash
grep -rni "strava\|/api/fitness" ../fitlink--frontend/src   # nothing
grep -rn  "auth/sessions\|logout-all"  ../fitlink--frontend/src   # nothing
```

**The Strava integration.** `oauth_accounts` and `fitness_connections`,
`AbstractOAuth2FitnessProvider`, `StravaProvider`, the OAuth state machine with
its own replay protection, and four endpoints — `POST /api/fitness/{provider}/connect`,
`GET /api/fitness/{provider}/callback`, `GET /api/fitness/connections`,
`DELETE /api/fitness/{provider}`. The frontend does not mention Strava anywhere.
A whole batch of integration work that no user can reach.

**Session management.** `GET /api/auth/sessions` lists a user's live sessions and
`POST /api/auth/logout-all` kills them. Neither is called from anywhere. This one
is security-shaped as well as a feature gap: a user who thinks their account is
compromised has no way to see their sessions or end them, and finding 2 below is
why that matters more than it looks.

Whether either was deliberately deferred is not something the code can say — it
is a question for the project owner, and it is the main input to "what is next".

### 2. A session that is used never expires, and `auth_sessions` is never swept

`AuthSessionService.authenticate` slides the expiry forward on every request:

```java
session.setExpiresAt(now.plusDays(sessionTtlDays));   // AuthSessionService:115
```

30 days, sliding, with **no absolute lifetime** — a token used once a month
stays valid indefinitely — and **nothing ever deletes a row**, so the table
grows for the life of the deployment. Revocation works and suspension cascades
correctly; this is about what happens when nobody revokes.

Sliding sessions are a normal choice and this is not a defect on its own. It
becomes one in combination: no absolute cap, no user-facing session list
(finding 1), and no sweeper. Any one of the three fixes most of it.

§0.2.6 named two tables that grow unbounded. This is the third, and the only one
where the rows are credentials.

### 3. A cleanup query exists and nothing calls it

```bash
grep -rn "deleteExpiredBefore" src/main src/test   # only its own declaration
```

`OAuthStateRepository.deleteExpiredBefore` is written, correct, and dead —
`oauth_states` accumulates one row per OAuth attempt forever because nobody
wired a `@Scheduled` to the sweeper that was already built for it. The
cheapest finding in any of the three sweeps: a scheduler class of about ten
lines, following `StaleCashPurchaseSweeper`, and `SchedulerLock` from §6w is
already there to keep it to one instance.

### What this means for the 360 tour

**The tour is not the next step, and not because something outranks it — because
it is blocked.** [FILE_SECURITY.md](FILE_SECURITY.md) §5 states it is not
functional and not tested, and its one hard rule — user-supplied tour assets must
never be served as same-origin trusted content — cannot be implemented before
there is somewhere to serve them *from*. §0.2 item 3 is that gap: no file
storage exists, `StorageProvider` is a seam, and certificates are still URL
strings. Building the tour before R2 means building the version whose security
rule cannot be honoured.

So the order that falls out of this sweep is: **3** (ten lines, closes a hole
somebody already wrote the fix for), then **1** — which is a product question
rather than an engineering one, and the only one of these that adds anything a
user can see — then **2**, then file storage, and the tour after it.

---

## 0.2d A fourth sweep, 2026-09-03 — nothing is blocking file storage

Run to answer one question before starting the next big thing: **is there
anything open that should be done first?** Answer: **no.** Six findings, none of
them a live defect, none of them a reason to delay §0.2 item 3.

This sweep asked what the previous three did not: *what did the code stop using
without deleting?* §0.2c 3 came out of exactly that shape — a repository method
that was written, correct, and called by nobody — so the check was generalised
and run over everything.

### 1. Eleven repository methods nobody calls

Of 242 declared across all repositories. **None is a live hole** — checked one
by one, and each has a live equivalent or was superseded:

| Method | What replaced it |
|---|---|
| `averageStarsForCoach`, `averageStarsForGym` | `RatingAggregateService` uses `countForCoach` + `sumStarsForCoach` and divides in `BigDecimal` — exact, where `AVG()` is a double |
| `findByProviderAndEventId` | webhook dedup catches `DataIntegrityViolationException` on `uq_provider_events_provider_event` instead. The race-free version won; this is the check-then-act leftover |
| `findByGoogleId` | `oauth_accounts` — `OAuthAccount`'s own javadoc says it replaces `User.googleId` |
| `findActiveBy{Booking,ClassRegistration,ClientPackage}Id` | QR credentials are reached by public id |
| `findByTokenExpiresAtBeforeAndNeedsReauthFalse` | nothing. See below |
| `countByUserId`, `existsByCoachIdAndClientIdAndSessionType`, `findByPromoCodeId` | unused, no equivalent needed |

**The one worth a second look** is `findByTokenExpiresAtBeforeAndNeedsReauthFalse`.
Its javadoc describes a proactive token-refresh sweep — find connections whose
token expires soon and are not already known-dead — and **that job does not
exist**. Exactly the shape of §0.2c 3. The stakes are far lower:
`freshAccessToken` refreshes lazily on use and marks `needsReauth` on failure,
so nothing is broken; the sweep would only move the refresh off the user's
request. Worth either writing or deleting, and deleting is defensible.

### 2. Six settings exist only as inline Java defaults

Read by `@Value` with a default, declared in no properties file, so an operator
reading `application*.properties` cannot see they exist:

```
fitlink.auth.session-ttl-days           :30         AuthSessionService
fitlink.auth.session-absolute-ttl-days  :90         AuthSessionService  (added in §6aa)
fitlink.payments.currency               :EGP        PaymentWebhookService
fitlink.qr.ttl-seconds.settlement       :900        QrCredentialService
fitlink.qr.ttl-seconds.entry            :60         QrCredentialService
fitlink.security.max-request-bytes      :10485760   RequestSizeLimitFilter
```

Nothing is broken — every one has a working default. But two QR lifetimes and a
request-size cap are security parameters, and a security parameter nobody can
find is a security parameter nobody reviews. They belong in
`application.properties` with their reasons, the way `fitlink.time-zone` now is.

### 3. Seven config keys read by nothing

All in `application-local.properties`. `fitlink.email.api-key` and
`from-address` are ahead of code, which is fine — §0.2 item 4. But
**`fitlink.fitness.fitbit.*` and `fitlink.fitness.garmin.*` are leftovers**:
`phase_al` narrowed the provider CHECK to `'STRAVA'` only and deleted those
rows. The keys are an invitation to fill them in and expect Fitbit to work.
Delete them.

### 4. Two more tables grow unbounded than §0.2.6 named

§0.2.6 named `idempotency_keys` and `provider_events`. Both are still unswept —
and so are **`notifications` and `qr_scan_events`**, which were never on the
list. `auth_sessions` and `oauth_states` are now swept (§6aa), so the pattern
and the two examples to copy both exist; `AuthSessionSweeper` is nineteen lines.

Ranking them honestly: `notifications` grows fastest and matters least;
`qr_scan_events` is an audit trail and should probably be *kept*, which is a
decision rather than an oversight and should be written down either way.

### 5. `User.googleId` is written and never read

Kept in sync during the `oauth_accounts` migration and never removed. A column
that is maintained and consulted by nothing is a future bug — somebody will read
it, believing it authoritative, after it has drifted.

### 6. The frontend swallows 91 errors

`.catch(() => {})` and friends, across 91 sites. Most are background loads that
should not break a page, and that is the right call. Some are not: clearing one
notification in `NotificationBell` swallows its failure, so the row stays and
the user is told nothing. Not a defect list — a pattern worth a pass, and one
that needs judgement per site rather than a sweep.

### What was checked and found clean

- **Zero `TODO`, `FIXME`, `XXX` or `HACK` in `src/main/java`.**
- **No empty catch blocks** anywhere in main.
- **No `console.log`** left in the frontend.
- **Webhook dedup is race-free** — the DB unique constraint, not a pre-check.
- **Rating averages are exact** — integer sum and count in `BigDecimal`, not
  a floating-point `AVG()`.

### The answer to "what next"

**Nothing here blocks file storage, and nothing here outranks it.** Everything
above is cleanup measured in minutes, and the two items with any weight —
the settings that should be visible (2) and the unbounded tables (4) — are
independent of it. §0.2 item 3 is the right next thing, and the 360 tour is
behind it.

---

## 0.3 Verification debt you are inheriting

**The role half is now checked every build (§6s), and the ownership half is
not.** `FrontendCallSurfaceTest` derives all 392 `(role, method, path)` calls
the 85 routed screens can make — from the frontend's own router, imports and
`src/api/` — and resolves each through the real `RolePolicy`. That is what
closed the 89-screen debt this section was written about, and it found five
more wrong entries on top of §6p's two.

> Note *why* the older tests missed all seven. `RolePolicyCoverageTest` asserts
> every endpoint **has** a rule. Every one of them had one. It was the wrong
> one, and no test on this side of the wire can know that — the caller settles
> it, and the caller lives in the other repo. §6s brings the caller here.

**What is still unverified is ownership.** A call the role rules permit can
still be refused by `OwnershipGuard`, which needs a database and a
relationship. Nine such calls were found and fixed (§6t) — by reading each one,
which is exactly the method this section exists to complain about. Nothing
drives that layer from the frontend's side, and building the equivalent is the
first item in §0.2.

> **Before the first deployment, still run with
> `fitlink.security.role-guard=report`.** It logs every refusal without
> applying it, so real traffic reveals a wrong entry without breaking anyone.
> Then switch to `enforce`. `ProductionSafetyCheck` refuses to boot in `report`
> mode, so this is a staging exercise, not a production one. It is now a second
> opinion rather than the only one — and worth keeping precisely because it
> sees what §6s cannot: real requests, with ownership applied, on paths built
> outside `src/api/`.

---

## 0.4 Traps that will cost you an afternoon

The first four are about this codebase; the last three are about Spring, and
each one was hit for real while building §6m–§6r.

- **A deploy failing with "Refusing to start" is `ProductionSafetyCheck`
  working.** Read the list it prints; fix the configuration rather than
  deleting the check (§6h).
- **A new endpoint that 403s for everyone is `RoleGuard` failing closed.** Add
  a rule to `RolePolicy`; do not add a bypass (§6g). Note that a single-`*`
  pattern does **not** cover a deeper path — that is exactly how the two 403s
  in §6p happened.
- **A new endpoint that 404s for everyone is `OwnershipGuard`, and the two
  guards fail differently.** 403 means the role rule; 404 means ownership. Any
  path carrying a `coachProfileId` is the coach's unless it is a public read or
  on `AFFILIATED_GYM_COACH_ROUTES` — including paths that do not start
  `/api/coaches`, like `/api/gyms/{gymId}/coaches/{coachProfileId}/packages` and
  `/api/bookings/coach/{coachProfileId}`. Seven endpoints were dead on that
  (§6t). Checking a fix needs both layers: widening one alone just changes the
  status code.
- **The release guard is `claimForRelease`, not the `settlementStatus` check
  above it.** Deciding on that check is exactly the bug that was fixed (§6i).
- **Two rules are held by row locks, not constraints, and nothing catches a
  miss.** A seat on a slot needs
  `AvailabilitySlotRepository.findByIdForUpdate` *before* it counts (§6m); a
  purchase's "you already have one of these" needs
  `ClientProfileRepository.findByIdForUpdate` (§6n). A new path that skips
  either can double-book or double-buy.
- **A `@Transactional` method a class calls on itself does nothing.** Spring
  applies it by proxy, and self-invocation never crosses the proxy. It is why
  `IdempotencyStore`, `WebhookEventStore` and `QrSettlementService` are separate
  beans rather than tidier methods.
- **A constraint violation cannot be caught inside its own transaction.** It has
  already been marked rollback-only, so returning normally fails the commit with
  `UnexpectedRollbackException` — an error nowhere near its cause. The claim
  throws and the caller catches, outside (§6q, §6r).
- **`@ConditionalOnMissingBean` only works in an `@AutoConfiguration`.** On a
  scanned `@Component` it is evaluated against a half-built registry and the
  bean silently does not exist — the context started with *no* `PaymentProvider`
  at all. `ProviderDefaults` is registered through
  `META-INF/spring/…AutoConfiguration.imports` for this reason (§6r).
- **`StoredUrlPolicy` matches literal hosts and does not resolve them.**
  Whoever adds the first server-side fetch of a stored URL must
  resolve-and-check at the point of fetch (§6k).
- **Media validation runs in `@PrePersist`/`@PreUpdate`** on five entities. A
  *new* media column has to be added to its entity's hook by hand (§6k).

---

## 1. The setup

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend` — Spring Boot 3.4.1, Java 21, Maven |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend` — React 18 + TS + Vite, Tailwind |
| **DB** | Postgres on **port 5434**, db `deeebb`, user `postgres`. The integration suite uses a second, throwaway db `fitlink_it` on the same server — §0.1 provisions it |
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

## 2. Commit history and the schema

**Current state — branches, heads, test counts, databases — is §0.1.** This
section is the older history and the schema convention, both of which age more
slowly.

The commits behind §6a–§6l, each verified green before it was made:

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

Everything from §6m onward is in the single commit named in §0.1 — six pieces
of work that share too many files to split without partial staging that could
not be verified. The commit message enumerates them and points here.

`backend` was pushed to `origin/backend` on 2026-08-30, everything through
`0c54ac3`. **Both branches are now ahead of their remotes and neither has been
pushed** (§0.1). "Nothing is deployed anywhere" refers to running environments,
not to the remote.

**Provisioning a fresh environment is now one file, not a chain.**
`baseline_2026_08_30.sql` is a complete schema snapshot of the local DB — 78
tables, structure only, taken at phase_al. A new environment runs that and
nothing else. See "Provisioning a fresh database" below for why the phase files
cannot do this job.

Still true: no environment other than the local databases exists, so nothing is
deployed anywhere. Anything under §5 (the destroyed dev password hashes, the
duplicated rate limiters, in-memory rate limiting) is also still live — being
committed did not make it fixed.

**The baseline has been amended by hand three times since it was cut** (§6o,
§6q, §6r) rather than re-dumped: the local Postgres is now 18, and its
`pg_dump` rewrites every CHECK constraint into a different-but-equivalent form,
so a re-cut would bury the real changes under several hundred cosmetic ones.
Each amendment was verified by restoring the whole file into an empty database
and diffing it against one built from the phase files.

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
| `phase_an_idempotency_keys.sql` | the `idempotency_keys` table — §6q. Applied to `deeebb` 2026-09-02. |
| `phase_ao_provider_events.sql` | the `provider_events` table — §6r. Applied to `deeebb` 2026-09-02. |
| `phase_am_package_delivery_mode.sql` | replaces `coach_packages.is_online` with `delivery_mode` (`IN_PERSON`/`ONLINE`/`BOTH`) — §6o. **Applied to `deeebb` 2026-09-02**; 3 rows carried across (2 ONLINE, 1 IN_PERSON) and the app boots clean against it. |

**The baseline now carries phase_am too, amended by hand rather than
re-dumped.** The local Postgres is 18 and its `pg_dump` rewrites every CHECK
constraint into a different-but-equivalent form, so a re-cut would bury one real
change under several hundred cosmetic ones. The file says so at the top of its
dump header. Verified: the amended `coach_packages` block matches what
`phase_am` produces on a database built from the old baseline.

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
- **A shell's working directory persists between tool calls.** A `cd` into a
  subdirectory stays in effect for every later command, so a heredoc writing a
  relative path lands somewhere unintended. Three integration tests were written
  to `it/support/src/test/java/...` this way and nothing complained: Maven globs
  `src/test/java/**/*.java` and javac tolerates a package/directory mismatch when
  files are passed by path, so the suite was green the whole time. It surfaced
  only in a commit's file listing. Use absolute paths, or check `pwd`.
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
| 1 | **Paymob and Google Calendar are simulated** | No real SDK call anywhere. Blocked on credentials and a merchant account, not on code. Since §6r the *seam* exists and the webhook is proven against a mock, so integrating one is a new class rather than a refactor — [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md). |
| 2 | **TLS termination itself** | The application half is now **done and rehearsed** (§6h): `application-prod.properties` sets `require-https` and `forward-headers-strategy` together, and `ProductionSafetyCheck` refuses to boot with only one. Verified under the prod profile — plain HTTP gets 302, `X-Forwarded-Proto: https` gets 401. Holding a certificate and terminating TLS remains deployment's, and no setting here can do it. |
| 3 | **No refresh-token split; 30-day sessions** | Deliberately left. Sessions are DB rows, `authenticate()` re-reads status and role on *every* request, and revocation is wired into suspension, password change and sign-out-all — so a refresh split would buy little that live revocation does not already give. Revisit if sessions ever move to a stateless token. |
| 4 | **Integration coverage: the hole is smaller and named** | 340 unit tests, **0 frontend tests**, plus 32 integration tests against a real Postgres (§6m–§6t), all of it now running in CI (§0.1). The four database primitives that carried three phases of concurrency work are exercised for real rather than modelled, and the exercise found a fifth that did not exist at all (slot capacity, since fixed). The suite now also covers duplicate purchases, idempotency and the payment webhook over real HTTP. **Still unexercised:** `lockSingleton()` has no test of its own; the ownership layer is asked its questions directly (§6t) but never driven end to end through a request; and the frontend still has no tests, only a compile. **And see §0.2a 10 for the part this row understates:** all 38 test classes are auth, money, QR or concurrency, so 23 packages — `nutrition`, `rating`, `workout`, `gym`, `pkg`, `schedule` among them — have no test of any kind. See §0.3, the bigger version of this row. |
| 5 | **Notifications never leave the database** | `NotificationServiceImpl` writes a row and logs a line. `EmailProvider` and `SmsProvider` are the seams (§6r) and neither has an implementation, so still no push, email or SMS, so a client only learns a booking was cancelled if they open the app. Waitlist offers suffer most — they expire on a timer nobody is told about. Delivery is a swap inside one class; the translatable key/params shape is already right. **Not to be confused with the audit trail added in §6l** — that records what happened for operators, not for users. |
| 6 | **No file *storage* exists — but documents are already being uploaded** — `StorageProvider` is the seam (§6r) | This row used to read "no file upload exists". That was true of the architecture and **false of the data**, which is how it went unnoticed: a coach's certification arrives as a base64 `data:` URL and is written to an unbounded `TEXT` column, from a **public** endpoint. Bounded and type-checked since §6k, but the documents still live in the database rather than object storage, there is no malware scanning, and profile/gym/panorama images remain client-supplied URL strings. See [FILE_SECURITY.md](FILE_SECURITY.md). |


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

### 6m. The integration suite (2026-09-02)

The suite that puts the database primitives in front of a real database, and
the overbooking bug it found on its first run.

**Where it lives.** `src/test/java/com/example/fitlink/it` — nine scenarios in
twenty-six tests, plus `it/support` (base class, fixtures, a stub scheduler). The
context runs on a real port, because `IdempotencyIT` has to go over HTTP.
`src/test/resources/application-it.properties` points at the throwaway
database and carries two committed, deliberately worthless test keys so the
suite does not borrow whichever developer's real ones are on the classpath.

**Running it.** `./mvnw -Pit verify`, once `fitlink_it` has been provisioned
(§0.1). `./mvnw test` is unchanged — no database — because
Surefire does not match `*IT.java` and Failsafe only exists inside the `it`
profile.

**What each test verifies, and how it was proved able to fail.** Every one was
run against a deliberately broken tree first; a test that cannot fail is worth
nothing here.

| Test | Primitive | Reverted to | It then |
|---|---|---|---|
| `EscrowReleaseConcurrencyIT` | `claimForRelease` | read-then-write | paid **1600.00** on a 200.00 payment (8 threads) |
| `RefundConcurrencyIT` | `findByBookingIdForUpdate` | `findByBookingId` | promised the client 200.00 while only 100.00 came off the payment |
| `QrRedemptionConcurrencyIT` | `QrCredential.@Version` | no `@Version` | settled **8 of 8** scans of one credential |
| `BookingSlotConcurrencyIT` (same client) | `uq_bookings_slot_client` | index dropped *and* lock removed | booked one client into one seat twice |
| `BookingSlotConcurrencyIT` (two clients) | *nothing existed* | — | **failed on first run** — see below |
| `DuplicatePurchaseConcurrencyIT` ×3 | *nothing existed* | — | **failed on first run** — see §6n |
| `CardMoneyBeforeSeatIT` ×2 | `@Transactional` atomicity | — | (asserts a guarantee rather than a primitive) |

**The bug it found.** A slot seats `max_clients` people, and
`SlotCapacityService.isFull` counts live bookings and pending reschedule
proposals against that number. Counting and then inserting is a read-then-write,
and — unlike the same-client case, which `uq_bookings_slot_client` refuses
outright — **no constraint can express "at most N rows"**. Two clients arriving
together for the last seat both counted it free and both got it. Two bookings
on a one-seat slot, reproduced on the first run of the test.

**The fix.** `AvailabilitySlotRepository.findByIdForUpdate` — a
`PESSIMISTIC_WRITE` read of the slot row, taken *before* the capacity check and
held to commit, in the two places a seat is reserved: `createBooking` and the
reschedule-proposal path. Whoever holds the lock is the only one counting; the
loser recounts after the winner commits, by which time the seat is visibly gone.
Code only — no schema change, so no new `phase_*.sql`.

**A side effect worth knowing.** The lock also makes `createBooking`'s
`existsLiveBySlotIdAndClientId` check sound, so the same-client case is now
guarded twice. Verified: with the lock in and `uq_bookings_slot_client` dropped,
that test still passes. The index is a backstop now rather than the only thing
holding the line.

**Three traps the suite is written around**, all of which would have made it
pass for the wrong reason:

- **`@Transactional` on a test hides every race** — one test transaction
  serialises all the threads. Nothing here is transactional; each thread opens
  its own through `IntegrationTestBase.inTransaction`, which is what a request
  does.
- **"Total refunded ≤ the amount" is not the invariant.** Two concurrent 50%
  refunds cannot exceed the amount whether or not the lock is there. What breaks
  is conservation: what the client is promised must equal what came off the
  payment *and* off the coach. That is what `RefundConcurrencyIT` asserts.
- **The eight `@Scheduled` sweepers fire once at context startup.** A write
  nobody asked for landing mid-race is how a suite gets disabled rather than
  fixed, so `NoBackgroundJobs` swaps in a `TaskScheduler` that accepts every
  task and runs none. A ninth scheduler is covered automatically.

**The safety rail.** `IntegrationTestBase` truncates all 80 tables before each
test, so it asserts the connection's catalog is `fitlink_it` and refuses to run
otherwise. One stale environment variable is all that stands between that
truncate and the developer's own database.

**One thing this makes slightly worse, stated plainly.** `createBooking` now
holds the slot lock across the whole transaction, including the
`platform_account` lock `recordSessionPayment` takes later — so its order is
slot → platform. `cancelBooking` runs the refund first and updates the slot
afterwards: platform → slot. That inversion is **pre-existing** (createBooking
already wrote the slot via `refreshFullFlag` before recording the payment), and
this change widens the window rather than creating it. Postgres detects such a
cycle and aborts one transaction with a deadlock error rather than hanging, and
nothing has been observed. A lock-ordering pass over booking / cancel /
reschedule / waitlist is worth doing before real traffic; it was out of scope
here and is not a reason to leave the overbooking race in.

**Not covered, and worth saying.** `lockSingleton()` on the platform balance is
exercised incidentally by the two money tests but has no test of its own. The
suite is four scenarios, not a general integration suite — nothing here tests an
HTTP layer, a controller, or authorisation end to end.

---

### 6n. Purchases, cash, and the duplicate rules (2026-09-02)

Asked: does card money reach the admin's credit before a seat is written; does
cash write the seat and raise a pending payment cleared by the scan; and can
anything be bought twice. Most of it was already built. One thing was not.

**Admin's My Credit exists and is the escrow.** `platform_account`, one row,
id 1 — read-only at `GET /api/admin/credit`, which returns the balance plus how
many held payments and held memberships make it up. Every card purchase lands
there first and moves to the coach or gym only on the QR scan:

| Bought | How it is held | Released by |
|---|---|---|
| Session | `payments.settlement_status = HELD` | `settleSession` |
| Class place | `payments.settlement_status = HELD` | `settleClass` |
| Package | `payments.settlement_status = HELD` | `settlePackage` |
| Membership | `client_memberships.settlement_status = HELD`, credited straight to the platform — no `payments` row, because the gym keeps 100% and there is no split to record | `settleMembershipEntry` |

**"Write the seat after the card payment" is already the behaviour, and cannot
be written the way it reads.** `chk_payments_shape` requires a `payments` row to
name its booking, registration or package, so the payment row is not insertable
until the thing it pays for exists — the row order is fixed by the schema. What
delivers the guarantee is that both are in one transaction: if the escrow credit
throws, the seat never existed. `CardMoneyBeforeSeatIT` asserts exactly that by
making `creditPlatform` fail and looking for wreckage — no booking, no payment,
no credential, no seat. It is the only test in the package that mocks anything.

> **This guarantee is free today and will not be under Phase 8.** Taking money
> becomes an external call a rollback cannot undo. A seat reserved against a
> charge that later fails will need a compensating action, and that is a design
> decision for the provider work, not something the transaction gives you.

**Cash was already the shape asked for**, for all four, and the scan is what
clears the pending entry:

| Bought | Row at choose-time | Pending list | Cleared by the scan |
|---|---|---|---|
| Session | PENDING | coach + gym | `settleSession` → `confirmSession` |
| Class place | PENDING | gym | `settleClass` → `confirmClass` |
| Package | PENDING | coach + gym | `settlePackage` → `confirmPayment` |
| Membership | PENDING | gym | `settleMembershipEntry` → `confirmPayment` |

The membership is the odd one: no credential is minted at purchase. Its QR is
the gym-entry pass, minted on demand by `QrHolderController`, and
`issueMembershipEntry` sets `CONFIRM_CASH` while the purchase is still PENDING —
so the first entry scan is what confirms the cash. Different lifecycle, same
outcome.

**The duplicate rules all existed. Two of them did not hold.** Every rule was
already written; the question was whether anything enforced it:

| Rule | Enforced by | Race-safe |
|---|---|---|
| One booking per (slot, client) | app check + `uq_bookings_slot_client` + the slot lock (§6m) | yes |
| One registration per (class, client) | app check + a unique constraint | yes |
| One active package per coach | `hasActivePackageWithCoach` | **no** |
| One active package-or-membership per gym | `hasActivePurchaseAtGym` | **no** |

The last two are count-then-insert with **nothing in the schema behind them** —
there is no unique constraint on `client_packages` or `client_memberships`, and
none could express the rule anyway: "active" depends on expiry, on sessions
remaining and on bookings already made against the package. That is a query, not
a predicate an index can hold. A double-tapped Buy button bought twice.
`DuplicatePurchaseConcurrencyIT` reproduced all three variants, including the
cross-table one — a package and a membership at the same gym, neither a
duplicate within its own table.

**The fix** is `ClientProfileRepository.findByIdForUpdate`: the buying client's
own row, locked before the rule is evaluated and held to commit, taken by
**both** `ClientPackageServiceImpl.purchase` and
`ClientMembershipServiceImpl.purchase`. It has to be the same lock in both, or
the cross-table case slips between them. The client row is the right thing to
lock — it is what all three rules are about — and it costs nothing to anyone
else, since two different clients never contend. Code only, no schema change.

This is the same shape as §6m, and the same shape idempotency takes in §6q. Worth noticing that three separate bugs in two days have been
"the rule is written, nothing enforces it under load". **When adding a rule of
the form "you already have one of these", the check is not the enforcement.**

---

### 6o. A package that covers both formats (2026-09-02)

Two things asked at once: confirm that holding a gym-affiliated coach's
in-person package blocks buying their online one, and give independent coaches
a package that covers both.

**The block is real, and it is two rules deep.** `hasActivePackageWithCoach`
refuses a second active package with the same coach regardless of format, and
`hasActivePurchaseAtGym` refuses one with *any* coach at that gym, membership
included. So a client holding the gym-placed in-person package cannot buy that
coach's online one — nor any other package at that gym.
`PackageDeliveryIT.GymAffiliatedCoach` pins both halves of it.

**Which is exactly why the both-formats option had to exist.** The rules are
right — they stop a client stacking claims on one coach — but together with a
boolean `is_online` they meant somebody who wanted the gym some weeks and video
others simply could not have it. One package covering both, drawing on one pool
of credits, is the way through.

**`PackageDelivery { IN_PERSON, ONLINE, BOTH }`** replaces
`CoachPackage.isOnline`. `covers(sessionIsOnline)` is the single place the
question is answered, and both spenders now ask it: `requireValidCredit` when a
booking draws on the package, and `RescheduleServiceImpl.coversMode` when a
session moves between formats (a BOTH package covers the move either way, at no
charge — the client already paid for both).

**BOTH is independent coaches only**, and that is a rule about who owns the
sale. A gym-affiliated coach's in-person packages are placed by the gym, on the
gym's floor and on the gym's revenue share; their online packages are their own.
One package spanning both would be half each, with no answer to who sold it or
how a session splits. `CoachPackageServiceImpl.create` refuses it with that
reason; `createForGymCoach` writes `IN_PERSON` whatever the request said.

**Schema.** `phase_am_package_delivery_mode.sql` adds `delivery_mode`, backfills
it (`is_online = true` → `ONLINE`, false → `IN_PERSON`; nothing becomes `BOTH`),
adds the CHECK, and **drops `is_online`**. Dropped rather than kept in step:
two columns saying overlapping things is how they come to disagree, and there is
no honest `is_online` value for BOTH.

> **Applied everywhere, 2026-09-02** — `fitlink_it`, the baseline, and `deeebb`.
> The dev database's 3 existing packages carried across (2 ONLINE, 1 IN_PERSON,
> none BOTH) and the app boots against it with no schema-validation error. Any
> *other* database still needs:
>
> ```
> psql -h <host> -p <port> -U <user> -d <db> -v ON_ERROR_STOP=1 \
>      -f src/main/resources/db/phase_am_package_delivery_mode.sql
> ```

**The API keeps `isOnline`, derived.** Requests read `deliveryMode` first and
fall back to `isOnline`; responses carry both, with `isOnline` true only for
`ONLINE`. A BOTH package therefore reports `isOnline: false` to a client that
has not been updated — understating what it covers rather than overstating it,
which is the harmless way round.

**Frontend** (`fitlink--frontend`): `src/lib/packageDelivery.ts` holds the
label, the accent and the `coversSession` check; the coach's package form offers
three choices instead of two (independent coaches only); and the badge sites —
coach packages, My Packages, coach detail, package pay, gym packages — read
`deliveryMode`. The one that mattered most is `ConfirmBooking`: it filtered
usable packages with `p.isOnline === sessionIsOnline`, which would have hidden
every BOTH package from every in-person booking. `deliveryMode.both` added to
en and ar.

**Verified:** unit and integration tests green, and driven in the browser
(§6p); `tsc --noEmit` and `vite build` clean; en/ar parity unchanged.

---

### 6p. Two 403s found by actually opening the screens (2026-09-02)

`phase_am` was applied to `deeebb` and the both-formats package (§6o) was
driven end to end in the browser: the coach's three-way delivery choice, a BOTH
package created and saved, the client buying it, and the same purchase paying
for an in-person session **and** an online one — 10 credits, then 9, one pool.
That worked. What the exercise turned up was two unrelated broken endpoints.

**The client's "Book a Session" panel answered 403 for everybody.**
`GET /api/coaches/*/availability/all` — US-43a, the list including taken slots
so a client can join a waitlist — had no rule of its own in `RolePolicy`. The
rule above it, `GET /api/coaches/*/availability`, matches a **single segment**,
so `/all` fell through to the `rule("/api/coaches/**", COACH)` catch-all and was
claimed for coaches. A client could not see any coach's slots at all.

**A coach's portfolio never rendered for a client**, the same way, and it was
closed twice over: no `ANY` rule in `RolePolicy`, and `portfolio` missing from
`OwnershipGuard.PUBLIC_COACH_READS`. Both now allow the **GET** only —
`isPublicRead` is gated on the method, so adding and deleting photos are still
the coach's alone.

**This is exactly the debt §0.1 predicted**, quoted there before either was
found: *"A policy entry that is wrong in the strict direction produces a 403 on
a working feature."* Worth being precise about why the existing tests missed it.
`RolePolicyCoverageTest` asserts every endpoint **has** a rule. Both of these
had one. It was the wrong one, and no unit test can know that — only opening the
screen can.

**The shape to watch for:** a single-`*` pattern does not cover a deeper path.
Any client-facing endpoint one level below one of the `ANY` reads needs its own
rule, or the owner's catch-all takes it. `RoleGuardTest.PublicCoachReads` now
pins both, including that the writes underneath stay refused.

**The other 89 screens were closed by §6s**, which did the same job
mechanically rather than by clicking, and found five more.

**Test accounts left in `deeebb`** by this exercise, additive and easy to spot:

| | |
|---|---|
| coach | `delivery-verify-coach@example.test` (user 44, coach_profile 6, approved by hand) |
| client | `delivery-verify-client@example.test` (user 45, client_profile 12) |
| data | coach_package 7 "Train Anywhere 10" (BOTH), client_package 5, slots 499/500, bookings 20/21 |

Both passwords are `VerifyPass123!`. Delete them when they stop being useful;
nothing else references them.

---

### 6q. Idempotency (2026-09-02) — brief §19

`Idempotency-Key` on the five endpoints where executing twice costs money or
takes a seat: `POST /api/bookings`, `/api/client-packages/purchase`,
`/api/client-memberships/purchase`, `/api/classes/*/registrations`,
`/api/payments`.

**What it is for, and how it differs from §6m/§6n.** Those two put row locks
behind rules the domain already had — one seat per slot, one active package per
coach — so a race cannot slip past a check. This is the other problem: a
*retried* request doing legitimate work twice. Two bookings on two different
slots break no rule, and no lock can tell them from two genuine ones. Only the
client knows the second was the same attempt, so only the client can say so.

**The mechanism.** `common/idempotency`, four small classes:

| | |
|---|---|
| `IdempotencyFilter` | the HTTP half — path list, fingerprint, replay, capture |
| `IdempotencyService` | the decision: Proceed / Replay / StillRunning / BodyMismatch |
| `IdempotencyStore` | the four transactional operations |
| `IdempotencyKey` | the row, and the claim |

The claim is an INSERT against `uq_idempotency_key_user`. It wins or it
conflicts, decided inside the statement — the same shape as `claimForRelease`.

**Four things that are load-bearing, three of them from the brief:**

1. **Scoped to the user.** A global key would let one client replay another's
   response by guessing one.
2. **The fingerprint is SHA-256 of the raw body.** Same key, different body →
   **422**, never a silent replay of the wrong answer.
3. **`IN_PROGRESS` → 409.** A duplicate that arrives while the first is still
   running is told to wait rather than executing.
4. **No key ⇒ no change.** Opt-in, so nothing breaks before the frontend sends
   one.

**Three decisions the brief left open:**

- **A filter, not a wrapper.** It needs the raw request body to fingerprint and
  the raw response body to store, and a controller wrapper has neither. Cost: it
  runs *before* `RoleGuard`, so a request those refuse claims a key and releases
  it a moment later. Untidy, harmless, and better than teaching the filter the
  authorisation rules.
- **A failed attempt releases its claim** (the row is deleted) rather than
  storing the failure. A client retrying after a 500 wants the work done, not a
  preserved error forever. There is deliberately no FAILED state.
- **A 2xx body over 64 KB also releases**, with a warning logged. It cannot be
  replayed faithfully and pretending otherwise is worse than the duplicate.

> **The trap that cost the most time, and it is not obvious.** Catching the
> unique-violation *inside* the claim's `@Transactional` method does not work:
> the violation has already marked that transaction rollback-only, so returning
> normally fails the commit with `UnexpectedRollbackException` — an error with
> no visible connection to its cause. The exception has to leave the
> transactional method and be caught outside, which is why `IdempotencyStore.claim`
> throws and `IdempotencyService.begin` catches. Both carry the note.

**Schema.** `phase_an_idempotency_keys.sql`, applied to `fitlink_it` and
`deeebb` and folded into the baseline. The amended baseline was restored into an
empty database and diffed against one built from the phase files: **columns,
indexes and constraints all identical**, 79 tables each.

**Frontend.** `api.postIdempotent`, `newIdempotencyKey()` and a
`useIdempotencyKey` hook; twelve call sites across ClassPay, CoachDetail,
ConfirmBooking, GymDetail, PackagePay and Pay now send a key. The key is
generated **per attempt, not per request** — one inside the submit handler
would be new on the second tap and protect nothing — and `reset()` on failure
keeps a retry that changes the body (card to cash, a promo added) from meeting
its own 422.

**Retention: nothing prunes `idempotency_keys` yet.** One row per key-carrying
request, unbounded. There is an index on `created_at` ready for a sweep of
COMPLETED rows older than a day or two; do it before the table matters.

**Verified.** Five integration tests over real HTTP (`IdempotencyIT`), which is
the only way to test a filter — replay, 422 on a changed body, two keys are two
attempts, absent key unchanged, and two simultaneous copies resolving to one
201 and one 409. Three of them fail with the filter disabled; the two that
assert *unchanged* behaviour correctly pass either way. Then driven in the
browser: the real purchase screen sent a key, the row was stored `COMPLETED`
with its 201 and body, replaying it returned that response with **no second
package and no second payment**, and a genuinely new key executed and released
its claim.

---

### 6r. Provider abstractions (2026-09-02) — Phase 8

Four seams, four defaults that admit to being defaults, and a payment webhook
that verifies what it is told. **No vendor is integrated, and that was the
requirement** — the brief is explicit that building Paymob, email or SMS was
not the job. The job was that building them later must not mean rewriting
booking, class, package, membership, penalty, escrow or ledger logic.

**Where it lives.** `com.example.fitlink.provider`, with the rule stated in its
`package-info`: *no class outside this package may import a vendor SDK.*

| Interface | Default | Consumer today |
|---|---|---|
| `PaymentProvider` | `MockPaymentProvider` | the webhook endpoint |
| `StorageProvider` | `InMemoryStorageProvider` | none — waits on R2 (FILE_SECURITY §4) |
| `EmailProvider` | `UnconfiguredEmailProvider` | **password reset**, via `EmailPasswordResetDelivery` |
| `SmsProvider` | `UnconfiguredSmsProvider` | none, deliberately |

**Password reset is the one that actually changed.** Its seam already existed
(§6d); what was missing was something behind it. It now defers to
`EmailProvider`, so wiring a mail provider makes reset work with no edit to the
service, the controller or the enumeration-safe response shape. Until then
`isConfigured()` is false and the endpoint answers 503, exactly as before.

**How a real provider displaces a mock.** `ProviderDefaults` is an
`@AutoConfiguration` with four `@Bean @ConditionalOnMissingBean` methods.
Registering a real bean anywhere stands the default down; no file here changes.

> **The trap, and it cost a context startup to find.**
> `@ConditionalOnMissingBean` is **only dependable in auto-configuration.** The
> first attempt put it on the four defaults as scanned `@Component`s, and the
> context failed to start with *no* `PaymentProvider` bean at all — the
> condition was evaluated against a half-finished registry. Auto-configurations
> are processed after every user bean, which is the ordering the condition
> needs. The class comment says so.

#### The webhook — brief §21, all four, each revert-proofed

`POST /api/payments/webhook`, public because a gateway has no session and
cannot be given one. Public means unauthenticated, not unverified: its
credential is the signature over the body.

| Requirement | Where | Removing it fails |
|---|---|---|
| Signature verification | `MockPaymentProvider.parseWebhook`, HMAC-SHA256 over the raw bytes, constant-time compare | `unsignedIsRefused`, `tamperedBodyIsRefused` |
| Replay / idempotent handling | `uq_provider_events_provider_event` — the insert is the claim | `replayIsHandledOnce`, `concurrentReplayIsHandledOnce` |
| Amount verification | against what the application recorded, not what the callback asserts | `wrongAmountIsRejectedButAcknowledged` |
| Currency verification | against `fitlink.payments.currency` | `wrongCurrencyIsRejected` |

Checked by breaking each one and watching the named tests fail, then restoring.

**Two things about this endpoint that read as bugs and are not:**

- **It takes `byte[]`, not a DTO.** A signature is over bytes. Letting Jackson
  parse first and verifying against the re-serialised result verifies a
  signature over something the sender never signed — and Spring will happily
  bind a record here, so the mistake is invisible.
- **It answers 200 to callbacks it refused on their merits.** A gateway treats
  a non-2xx as "resend", for hours. A wrong amount is not a transport failure
  and resending will not fix it, so it is recorded, audited and acknowledged.
  Only a *verification* failure gets a 400 — that one is not from the provider.

**It does not move money**, deliberately. The money model records a payment at
purchase, splits it then, and holds it until the QR scan; a gateway confirming
a charge does not change whose money it is. Making purchases gateway-first is a
coherent alternative and a much larger change —
[PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md) §4 puts
that decision, and the compensating action a real gateway will need, in front of
whoever wires Paymob rather than letting it be arrived at by accident.

**The mock signs for real.** A mock that accepted any callback would let all
four requirements be implemented wrongly and still pass. It charges nothing and
`isConfigured()` is false; the HMAC is genuine.

**Schema.** `phase_ao_provider_events.sql`, applied to `fitlink_it` and
`deeebb`, folded into the baseline, and the amended baseline diffed identical
against a phase-built database on columns, indexes and constraints.

> **Why `provider_events` is not `idempotency_keys`.** Reusing it was the
> obvious move and it is wrong twice. That table's `user_id NOT NULL REFERENCES
> users(id)` is the property §6q exists to hold, and a webhook has no user — so
> reuse means making it nullable, which weakens exactly that. It would also
> break the dedupe: Postgres treats NULLs as distinct in a unique index, so two
> webhooks with the same event id would both insert. Two tables, one mechanism.

**The seam is tested, not just documented.** `ProviderSeamTest` fails if any
class outside the package names a concrete provider — verified by naming
`MockPaymentProvider` in `PaymentServiceImpl` and watching it fail. Its
vendor-import half cannot bite until an SDK is on the classpath (the compiler
refuses first); it is written now because that is the moment it becomes the only
guard, and nobody adds one in the same commit as the shortcut.

**Documents.** `SECURITY_REVIEW.md` and `PAYMENT_INTEGRATION_READINESS.md`
complete the brief's set of six. `SECURITY_ARCHITECTURE.md` §9 was refreshed —
three of its "not built" rows are now built, and a row for the role-policy
verification debt was added, which is the largest thing actually outstanding.

---

### 6s. The other 89 screens, without opening any of them (2026-09-02)

§6p's two 403s were found by opening two screens. The obvious next step was to
open the remaining 89. That is the wrong shape of work: a day of clicking,
proving nothing the next commit cannot undo, and only as good as whoever
remembers to reach the tab behind the modal with the right data loaded.

**The question answers statically.** The router says which role's
`ProtectedRoute` reaches each screen; the screen's import closure says which
`src/api/` functions it can reach; those functions say which method and path.
`tools/extract-call-surface.mjs` (frontend) walks that and emits every
`(role, method, path)` the app can issue — **392 of them, across all 85 routed
screens** — into `src/test/resources/frontend-call-surface.json` here.
`FrontendCallSurfaceTest` resolves each through the real `RolePolicy` and fails
on any call `RoleGuard` would refuse. It runs in about a second, every build.

```bash
npm run call-surface     # in the frontend repo; rewrites the snapshot here
```

**Forgetting to run it is caught by CI.** `.github/workflows/call-surface.yml`
on the `frontend` branch regenerates the surface and diffs it against the copy
on `backend`, failing with the calls that appeared or vanished. Without it the
snapshot rots silently — the test's floors only catch a file that has lost most
of its content, not one that is a screen or two behind. The generator sorts its
walk and orders rows totally for this job's sake: `readdir` order is the
filesystem's and differs between a Mac and CI's Linux, which would have made the
check diff against itself.

Because the two branches check each other, **push `backend` before `frontend`**
when a change touches both. The other order leaves the workflow comparing
against a snapshot that has not landed yet.

**Five more wrong entries**, on top of §6p's two — the same shape every time, a
rule that existed and named the wrong party:

| Endpoint | Was | Now | What settled it |
|---|---|---|---|
| `POST /api/bookings/*/reschedule-requests` | `CLIENT` | `CLIENT_OR_COACH` | `rescheduleRequestVisibleTo`: "proposed by either and approved by the other". The GET one line below already had both |
| `/api/reschedule-requests/**` | `COACH` | `CLIENT_OR_COACH` | the other half of the same handshake — a client approving a coach's proposal was refused outright |
| `PATCH /api/bookings/*/confirm-assignment` | `COACH` | `COACH_OR_GYM` | the gym's pending-assignments button calls this **or** `reassign-coach`, which was already `GYM` |
| `PATCH /api/classes/*/registrations/*/attend` | `COACH_OR_GYM` | `ANY` | the controller: "US-13b — client confirms they attended, unlocking the gym rating step" |
| `/api/health-metrics/*/annotations` | `CLIENT` (family) | `CLIENT_OR_COACH` | the POST takes its author from `requireOwnCoachProfile`, so under `CLIENT` **nobody at all** could call it |

The last one is worth the extra second: it was not a screen refused, it was an
endpoint that could not be reached by any role — the client refused by the
controller, the coach refused by the guard. Coverage was green throughout.

`RoleGuardTest.SharedWorkflows` pins all five directly, including the writes
either side of them that must stay refused, so the snapshot is not the only
thing holding the answers.

**Nine calls were quarantined rather than fixed** — all nine are now closed in
§6t, and the `KNOWN_BROKEN` table they lived in is empty. They are recorded here
because the shape is worth recognising again: made with the role shown, refused
for a reason that is not a wrong role rule.

- **Six are the gym reaching into `/api/coaches/{id}/…`** — its Sessions tab
  retimes and cancels an affiliated coach's slots, sets their working hours,
  reads their pending cash; its Packages tab lists their package clients; and
  `GET /api/bookings/coach/{coachProfileId}` carries a coach id too.
  `OwnershipGuard.ownsCoachProfile` compares identities and knows nothing about
  affiliation, so all six are a **404 before any role rule is consulted** —
  widening `RolePolicy` would change the status code and fix nothing.
  The two layers disagree: `bookingVisibleTo` admits the manager because "the
  gym settles cash and assigns coaches for its affiliated staff", and
  `ownsCoachProfile` does not. Resolving that is a decision about the ownership
  model, which is why it is recorded rather than taken.
- **`PATCH /api/packages/*/deactivate` from the gym's Packages screen** is the
  opposite case — `coachPackageOwnedBy` refuses it *deliberately*: "a package is
  the coach's own product, the gym takes a cut of it but does not edit it". The
  button contradicts a decision already made.
- **`POST /api/coaches/*/inquiries` from the coach's ClientDetail** and
  **`PATCH /api/inquiries/*/respond` from the client's Inquiries** are a matched
  pair: both screens implement coach→client outreach, and the backend models
  client→coach (`send` calls `requireOwnClientProfile`; `inquiryAnswerableBy`
  admits the coach). One direction is wrong and it is a product question, not an
  authorisation one.
- **`POST /api/disputes` from the coach's MyBookings** raises a dispute whose
  `raisedBy` is the coach — and `DisputeServiceImpl.raise` calls
  `incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser())`, so a coach
  reporting their own session increments their own suspension counter.

**Eleven more are excused as role-conditional**, in the extractor's
`CONDITIONAL` table with a reason each: reachability says a screen *can* reach a
module, not that it does, so `AuthContext`'s `switch (user.role)` branches,
`PenaltyPay`'s `payer` prop and `disputesApi.raise`'s four id branches all get
attributed to roles that never take them. Over-approximating is the safe
direction here — a false alarm costs a triage, a missed call ships a 403.

**What this does not prove.** Role, not ownership; source, not a browser. The
first is why the six above exist and the second is why the
`fitlink.security.role-guard=report` staging pass is still worth running: real
requests exercise ownership too, and see paths built outside `src/api/`.

---

### 6t. Closing the nine (2026-09-02)

§6s found nine calls it could see but not settle: made with the role shown,
refused a layer lower. All nine are closed. They were three different bugs
wearing the same symptom, and only one of them was in the authorisation code.

**Six were one missing relationship.** `OwnershipGuard.ownsCoachProfile`
compares identities, which is right for a coach's own data and wrong for the
routes their *employing gym* runs. The rest of the codebase already disagreed
with it — `bookingVisibleTo` admits the manager because "the gym settles cash
and assigns coaches for its affiliated staff", and
`POST /api/gyms/{gymId}/coaches/{coachProfileId}/packages` exists for no reason
other than a gym placing a package for an affiliated coach. Six screens sat on
that disagreement answering 404.

The seam is `AFFILIATED_GYM_COACH_ROUTES` — an allowlist beside
`PUBLIC_COACH_READS`, because this is still the coach's data and something new
under `/api/coaches/{id}/…` should be theirs until someone decides otherwise:

| | |
|---|---|
| the gym gets | `availability`, `working-hours`, `session-payments`, `package-clients`, `packages`, and `GET /api/bookings/coach/*` |
| the coach keeps | earnings, templates, plans, certifications, portfolio, pricing, the profile — everything else |

Both halves of `affiliatedGymOperates` are load-bearing: without the route test
a gym would get every endpoint under an affiliated coach, earnings included;
without the affiliation test every gym would get every coach. `RolePolicy` was
widened to `COACH_OR_GYM` on exactly those routes, and three queries
(`availabilitySlotOwnedBy`, `coachPackageOwnedBy`, and the new
`coachAffiliatedWithManager`) now admit the manager.

> A seventh call of the same shape turned up while fixing these:
> `POST /api/gyms/*/coaches/*/packages` carries a `coachProfileId` too, so the
> gym's package-create form was 404ing as well. §6s could not see it — that
> test checks role, and the role rule for it was always right. It is fixed by
> the same seam.

**One was a stale comment beating a live endpoint.** `coachPackageOwnedBy` said
a package is "the coach's own product — the gym takes a cut of it but does not
edit it", while the endpoint two files over let a gym create one. A gym that can
create a package and never retire it is the worse of the two readings, so the
query widened and the comment now says why. **This is the one judgement call in
§6t**; the other eight follow from something the code already asserted.

**Two were an inquiry pointing the wrong way.** `CoachInquiry` is documented as
"a coach reaching out to a prospective client (mirrors GymInvitation, but coach
→ client)", the service notifies the *client* to "open Inquiries and reply", and
the client is who can block them. The guards had it backwards: the route rule
admitted a client to `POST /api/coaches/*/inquiries`, `requireOwnClientProfile`
pinned the *recipient* to the session, and `inquiryAnswerableBy` let the sender
answer their own message. The result was another endpoint reachable by nobody —
a client passed the route rule and was refused by `ownsCoachProfile`, a coach
never passed the route rule. Send now pins the sender, the client answers, and
**both frontend screens were already correct and needed no change**, which is
the clearest evidence of which side had it wrong.

**One was a button that should not exist.** The coach's MyBookings offered
"report a problem", which raises a dispute — and `DisputeServiceImpl.raise`
calls `incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser())`. A
coach reporting their own session moved themselves toward auto-suspension.
Removed; the client's dispute is still shown to the coach, raising one is the
buyer's.

**Tests.** The three layers are pinned separately because each can fail alone:

- `RoleGuardTest.AffiliatedCoaches` / `.Inquiries` — the role half.
- `OwnershipGuardAffiliatedGymTest` — that the guard asks the right question on
  the right routes, and refuses another gym's coach, a client and a second
  coach. Stubbed answers; it proves the routing, not the SQL.
- `OwnershipRelationshipIT` — the four queries in front of Postgres, each asked
  once about a party it must admit and once about a party it must not. This is
  the one that matters: a join silently returning zero for every affiliated pair
  would leave the mocked test green and all six screens dead.

Reverting any one layer fails its own tests; checked for each.

**What is still not proven.** The same thing §6s could not prove, minus these
nine: no test walks the frontend's calls through `OwnershipGuard` the way
`FrontendCallSurfaceTest` walks them through `RolePolicy`. Ownership needs a
database and a relationship, so the equivalent has to live in the integration
suite. Finding these nine took reading each one by hand.

### 6u. Phase 1 of the audit fixes (2026-09-02) — §0.2a 1, 3 and 5

The three defects an ordinary authenticated client could exploit. Chosen as one
batch because they are all small and all local; the remaining eight are either
a design decision (§0.2a 2), mechanical breadth (6, 7) or a programme (10, 11).

**Migration: `phase_ap_promo_redemption_limits.sql`**, applied to `deeebb` and
`fitlink_it` and folded into the baseline. Two columns, two CHECK constraints,
two indexes. No table.

#### The booking price is now the server's

`CreateBookingRequest.price` was written straight onto the booking and charged.
It is now an **estimate that is checked and never charged**:
`BookingServiceImpl` resolves the real figure through `SessionPricingResolver`
from the slot's own coach and `deliveryMode`, and refuses the booking if the
request disagrees.

Three details worth keeping:

- **Resolved from the slot's delivery mode, not the requested session type.**
  Those two are separately validated against each other later in the method, but
  taking the price off the slot means they cannot disagree in the first place.
- **The same resolver already backs the price the client is shown**
  (`AvailabilityServiceImpl`) and the gap charged on a reschedule
  (`RescheduleServiceImpl.priceDifference`). Three callers, one source, agreeing
  by construction rather than by discipline.
- **An unpriced coach now fails loudly.** `resolve` returning null throws rather
  than defaulting to zero. This should be unreachable — slot creation refuses to
  publish a slot in a mode the coach has not priced — but "should be
  unreachable" and "becomes free if it happens" is how the original bug read.

A mismatch answers *"the price of this session has changed, please refresh"*,
which is also what catches the frontend's `price: price ?? 0` when its own
lookup fails. That path used to book the session free with the coach paid
nothing, and needed no attacker at all.

**No frontend change was needed.** The UI already sends the price it looked up,
so the honest path still matches; the request shape did not change, so the
call-surface snapshot (§6s) is untouched and the §0.1 push-order rule does not
apply to this commit.

#### Credit cannot be spent twice

`createBooking` now loads the client with `findByIdForUpdate` instead of
`findById`. One line, and the repository method already existed —
`ClientMembershipServiceImpl` has used it against this exact shape since §6n.

**Lock order is now load-bearing: client → slot.** Nothing may reverse it.
`RescheduleServiceImpl` locks a slot and never a client, so the order is
consistent today, and a future path that takes both in the other order
deadlocks against booking. It is commented at the call site.

#### Promo codes cannot be redeemed past their limit

`redeem` now re-reads the promo code under `findByIdForUpdate` **before**
counting anything, and `checkEligible` enforces three caps: `singleUse`, a new
`maxRedemptions` (total) and a new `maxPerClient`.

Two decisions in here worth knowing about:

- **A row lock, not a unique index.** An index can only say "at most 1", and
  the caps are "at most N". Locking the code row is the same move
  `EarningsCreditService.movePlatform` already makes on the platform balance.
- **The lock is taken by `redeem` and deliberately not by `validate`.**
  `validate` is an advisory "would this work?" for the UI; taking a write lock
  to answer it would let any client serialise everyone else's redemptions of a
  popular code. The window that leaves is harmless — validate can say yes and
  redeem then say no, which is what happens anyway when somebody else redeems
  the last use a moment later.

**Behaviour change, deliberate:** `max_per_client` defaults to **1**, so a code
that was previously repeatable by one client forever is now once each. That
seemed the right default for something called a promo code, and it closes the
hole by default rather than on request. NULL still means unlimited. If that is
wrong for the business it is one line in `phase_ap`.

> A false start worth recording: `max_per_client` was first written `NOT NULL
> DEFAULT 1`, which contradicts the entity's "null means unlimited" *and* the
> CHECK constraint written beside it (`IS NULL OR > 0`). A NOT NULL column has
> no way to say "unlimited". The test caught it; the column is nullable.

#### Nine new integration tests, and all nine were made to fail first

`BookingPriceIT` (5) and `PromoRedemptionConcurrencyIT` (4). Integration rather
than unit because two of the three fixes *are* database primitives — a
`PESSIMISTIC_WRITE` read is not something a mock can have an opinion about.

These are also the **first tests of any kind** for booking creation and for the
`promo` package, both of which were on §0.2a 10's list of untested packages.
That list is why two of these three defects existed.

Each fix was reverted in turn and the suite re-run, per the rule in
`IntegrationTestBase` that a test which cannot fail is worth nothing:

| Revert | What failed, and how |
|---|---|
| trust `request.price()` again | 4 of the 5 price tests; the 1 EGP booking went through |
| `findByIdForUpdate` → `findById` for the client | `creditCannotBeSpentTwice` — **2 bookings paid from one balance** |
| drop the promo code lock | both race tests — **2 redemptions of a single-use code** |

#### What this broke on the way, and why it was the fixture's fault

Making the price server-derived broke three existing integration tests, which
is the useful part of the story. `BookingSlotConcurrencyIT` and
`CardMoneyBeforeSeatIT` built a coach with **no pricing row at all** and passed
a price in the request — a state production cannot reach, since slot creation
refuses to publish a slot in an unpriced mode. The fixture was modelling
something impossible, and only the request-body price had been hiding it.

`Fixtures.coach()` now prices the coach it creates (`DEFAULT_SESSION_PRICE`),
and the two tests send no price estimate, because neither has an opinion about
money. Worth remembering when writing the next booking test: **a fixture coach
must be priced, or every booking through it fails.**

**Tests at the end of this phase: 340 unit + 41 integration, 0 failures.**
Nothing else changed.


### 6v. Phase 2 of the audit fixes (2026-09-02) — §0.2a 2 and 4

The balance ledger. No migration: this is entirely about how the existing
columns are written.

**First, an upgrade to what §0.2a claimed.** Finding 2 was *read and traced*.
It is now *reproduced*: `BalanceLostUpdateIT` releases two held payments for one
coach at once against the unfixed code and the coach ends on **200.00 where
400.00 was owed**. Half the money, gone, with no error anywhere. The gym case is
the same. Nothing in the previous suite could see it — the escrow tests race
eight releases of *one* payment and are saved by a conditional UPDATE on the
**payment row**, and two different payments never contend for that row.

#### Two shapes, two primitives

The twenty-odd mutation sites are not all the same problem, and using one answer
for both would have been wrong:

| Shape | Example | Primitive |
|---|---|---|
| **Plain delta** — new value does not depend on the old | credit a coach their share | `UPDATE … SET credit_balance = credit_balance + :delta` |
| **Check-then-act** — new value is computed *from* the old | "pay out everything", "clear what is owed" | `findByIdForUpdate` row lock |

A delta cannot express "set it to zero and tell me what it was", and a lock is
heavier than a delta needs. The split is the design.

**All delta movement now goes through one place.** `EarningsCreditService` grew
`moveCoach` / `moveGym` / `moveClient`, and `penalty`, `appeal`, `schedule`,
`reschedule`, `dispute`, `suspension` and `booking` call those instead of each
writing `setCreditBalance(getCreditBalance().add(…))` for themselves. The client
side is in there too — a client's balance is not an "earning", but it is the
same column with the same race, and a second primitive would have drifted.

> **The `refresh` is not decoration.** A bulk update leaves the entity holding
> the old figure, and nothing in this application is `@DynamicUpdate` — so a
> later flush that dirties that entity on *any* field writes every column,
> including the stale balance, straight back over the update. Refreshing inside
> the primitive means no caller can reintroduce the bug from a distance. This is
> the same family as the §4 detached-entity trap.

**Six methods take a lock instead**: `payOff`, `payOffCoach`, `payOffGym`,
`redeemCoachCredit`, `redeemGymCredit`, `redeemClientCredit`. `redeemPaysOutOnce`
shows why — unlocked, two concurrent cash-outs each pay out the **whole**
balance. The lock must be the first touch of the row in the transaction, because
a `FOR UPDATE` on a row the persistence context already holds takes the lock and
hands back the cached copy; the repository javadoc says so at each one.

#### Loyalty (§0.2a 4)

Same two shapes. Awards are deltas (`addToLoyaltyPoints`); `LoyaltyPerkServiceImpl.redeem`
is check-then-act and takes two locks — the perk, for its `redemptionLimit`, and
the client, for their points. `awardForGymEntry` also picked up the
`@Transactional` its four siblings had, which was latent rather than broken: its
one caller is transactional, but `award` reads a lazy association, so the first
caller to reach it outside a transaction would have got a
`LazyInitializationException`.

#### A test that did not prove what it looked like it proved

Worth recording, because it nearly went in as-is.

`pointsCannotBeSpentTwice` races two redemptions of **one** perk by a client with
exactly one perk's worth of points, and passes. It looks like it proves the
client lock. **It does not** — both redemptions contend for the same *perk* row,
so the perk lock serialises them and the test stays green with the client lock
removed entirely. That was found by reverting, not by reading.

The case that earns the client lock is one client redeeming **two different**
perks at once: two perk rows, two locks, nothing serialising them but the
client's own row. `pointsCannotBeSpentAcrossTwoPerks` is that test, and without
the client lock it hands out two perks for one perk's worth of points and leaves
the client on **-100**.

The general lesson, and it applies to the rest of §0.2a: *a concurrency test
passing tells you the scenario is safe, not that the guard you just added is the
thing making it safe.* Revert the specific guard, not just any guard.

#### Verification

Every fix reverted in turn:

| Revert | What failed |
|---|---|
| `moveCoach`/`moveGym` back to read-modify-write | `twoPaymentsOneCoach`, `twoCreditsOneGym` — **200.00 of 400.00** |
| `lockCoach` → `findCoach` in `redeemCoachCredit` | `redeemPaysOutOnce` — **two full payouts** |
| client lock in `LoyaltyPerkServiceImpl.redeem` | `pointsCannotBeSpentAcrossTwoPerks` — **two perks, one perk's points** |
| `addToLoyaltyPoints` back to read-modify-write | `twoAwardsOneClient` — **5 points where 10 were earned** |

`PenaltyLedgerTest` needed rewriting rather than restubbing. It asserted the
transfer invariant by reading the two entity balances, and the arithmetic has
moved into a collaborator — so it now asserts the equal-and-opposite
*movements*, which is what that layer is actually responsible for, and the
arithmetic itself is asserted against a real database in `BalanceLostUpdateIT`.
One trap in doing that: `eq(new BigDecimal("-100.00"))` does not match
`-100.0000`, because `BigDecimal.equals` is scale-sensitive. Compare captured
values with `isEqualByComparingTo`.

**Tests: 340 unit + 48 integration, 0 failures.**

#### What is still open in this area

Every remaining `setCreditBalance` in the codebase is one of the six locked
check-then-act methods, the platform account (already locked), the booking credit
spend (locked in §6u) or the perk redemption (locked here) — checked by grep, and
worth re-running that grep after any change here.

The eventual destination is still an append-only ledger table where the balance
is a sum rather than a column (§0.2a 2 listed it as option (c)). That would also
give the audit trail in §0.2.7 somewhere to live. Not needed now, and a much
bigger change than this one.


### 6w. Phase 3 of the audit fixes (2026-09-02) — §0.2a 8 and 9

The two scheduler defects. No migration, and — the surprise of this phase — no
Redis.

#### 9: one bad booking no longer stalls the sweep

`BookingAutoCompletionScheduler` called `completeBooking` in a bare loop. One
booking that threw aborted the run, and because the sweep re-selects the same
overdue rows every five minutes it aborted at the same row on every subsequent
run — auto-completion stopped for **every** booking behind it, permanently, and
the only symptom was a stack trace on a timer.

Five lines of try/catch, copied from `ClassAttendanceAutoCompletionScheduler`,
which has had exactly this guard and exactly this comment since it was written.
The lesson had been learned once and applied to one of the two files.

#### 8: one instance runs each job

`SchedulerLock` wraps each of the eight `@Scheduled` methods in a Postgres
advisory lock keyed on the job's name. A second instance is turned away and
does nothing, which is the correct outcome — the instance holding the lock is
already doing this run's work, and the next tick is minutes away.

**§0.2a expected this to wait for the Redis decision in §0.2.5. It did not need
to,** and the reason is worth keeping, because it also says why the rate limiter
still does need Redis:

> Scheduling needs shared **exclusion** — "is anyone else running this?" — and
> Postgres gives that away in one function call. Rate limiting needs shared
> **counters**, which Postgres does not give away and Redis does. They looked
> like one problem because both are "per-instance state that should be shared".
> They are not.

Three decisions inside it, each with a trap behind it:

- **An advisory lock, not a `scheduler_locks` lease table.** The usual answer
  (ShedLock's) needs a `locked_until` lease so a crashed holder does not block
  the job forever. Postgres gives that away too: a **session** advisory lock is
  released when the connection ends, however it ends. A killed instance drops
  its TCP connection and the lock goes with it. No lease to tune, no clock to
  trust, no table to migrate.

- **A connection held explicitly for the job's duration.** A session advisory
  lock lives on one connection, and a pooled `JdbcTemplate` promises nothing
  about using the same one twice — so lock and unlock would land on different
  connections and the unlock would silently do nothing.

- **Not `pg_try_advisory_xact_lock`.** The transaction-scoped variant releases
  itself and needs no held connection, which is tempting. It would also force
  the whole job to run inside one transaction, and that would quietly destroy
  the per-item transactions the two auto-completion sweeps depend on — the same
  property finding 9 above is about. Holding a connection is cheaper than
  breaking that.

- **CRC32 for the key, not `String.hashCode()`.** The key has to mean the same
  thing in every process, and `hashCode` is only contractually stable within one
  JVM run. Two instances disagreeing about the key for one job would each take a
  different lock and both run it — the exact failure this class prevents, and it
  would look like the class simply not working.

#### Verification

Six new tests: four in `SchedulerLockIT`, two in
`BookingAutoCompletionSchedulerTest`. The lock ones are integration tests
because the mechanism *is* `pg_try_advisory_lock` and a mock cannot have an
opinion about whether it excludes anybody; the stall one is a unit test because
what it checks is control flow, and a mock that throws on demand states that
better than a real failure that is hard to stage.

Two of the lock tests are about the failure mode that is *worse* than the bug:
a lock that is never released runs the job once and then never again, and the
first run looks perfectly fine. So one test runs the job twice in a row, and
one throws from inside the job and then checks the lock is still takeable.

| Revert | What failed |
|---|---|
| drop the try/catch | `oneFailureDoesNotStrandTheRest` — the exception escapes and bookings 2 and 3 are never reached |
| `tryLock` returns true unconditionally | `secondCallerIsTurnedAway` — the job body runs twice |

> A process note: the first attempt at that second revert used a shell one-liner
> whose `&&` was mangled by escaping, so the edit never applied and the test
> "passed" against unmodified code. A revert check that silently does not revert
> is worse than no revert check, because it manufactures confidence. Check that
> the edit landed before trusting the run — `grep` for the marker.

**Tests: 342 unit + 52 integration, 0 failures.**


### 6x. Phase 4 of the audit fixes (2026-09-02) — §0.2a 6 and 7

Input validation and what each failure answers. One fix seen from two sides, so
they were done together. No migration.

#### The line between 400 and 409

Forty conditions meaning "your request is malformed" answered **409**, which
says the opposite: the request was fine and the world was not. A caller could
not tell "you sent nothing" from "that slot is already taken", so nothing could
decide whether retrying unchanged had any hope.

`BadRequestException` → 400 now exists, and the rule for which is which is
stated in its javadoc and enforced by choosing carefully rather than by pattern:

| | |
|---|---|
| **400** | decided by the request body **alone** — it can never succeed as written |
| **409** | needs stored state to know — it would have succeeded a moment ago |

That rule is why *"stars must be between 1 and 5"* became a 400 while *"reversal
amount must be between 0 and the amount still owed"* stayed a 409: the second
one's bound comes from the database. Same for *"only a waiting entry can be
left"* and *"gender must be set to compute BMR"* — both read stored state, both
stayed. **Forty converted, five deliberately not.**

#### Validation that actually runs

`@Valid` on all **110** request bodies, and constraints on the DTOs behind the
money and identity paths — booking, package, membership, payment, promo,
rating, health, loyalty, specialty. `spring-boot-starter-validation` was already
a declared dependency; it had simply never been used.

Most constraints **mirror a check the service already made**, so they change no
behaviour — they move the rejection earlier, state it once instead of three
times, and make it consistent. The service checks stay as defence in depth.

Two are genuinely new and deliberate:

- **`weightKg` and `heightCm` are now bounded** (20–500kg, 50–270cm). The
  service required them to be *present* and never checked they were *plausible*,
  so a negative weight computed and stored a nonsense BMR. The bounds are wide
  on purpose: they exclude nonsense, not unusual people.
- **`discountValue` must be positive.** A negative discount is a surcharge.

**Not yet constrained:** roughly eighty further request DTOs carry `@Valid` but
no annotations, which is a harmless no-op. Adding them is additive and can
happen in batches; the plumbing that makes them mean anything is what landed
here.

#### Two bugs found by writing the tests

Neither was on the audit list; both are the same shape as things already fixed.

- **A rate limiter answering 409.** `FitnessConnectionController.limit` threw
  `ConflictException` for "too many attempts". `TooManyRequestsException`
  already existed and `GlobalExceptionHandler` already mapped it — with a
  comment saying a limiter's refusal must never be mistaken for the failure it
  was protecting against. This was the one caller not using it, so a client
  backing off on 429 saw a 409 and had no reason to wait.

- **The right path with the wrong verb returned 500.** A draft test posted to a
  GET-only path and got a server error. Spring raises
  `HttpRequestMethodNotSupportedException`, nothing handled it, and the
  catch-all reported the caller's mistake as a server fault while logging a
  stack trace per hit. This is *identical* to the `NoResourceFoundException`
  case fixed earlier for unmapped URLs — that one was fixed and this one was
  left, because nothing had ever tried the wrong verb on a real path. Now 405.

`HttpMessageNotReadableException` got the same treatment: malformed JSON was a
500 and is now a 400.

#### Ownership runs before validation, and that is the right way round

Worth knowing before writing the next test here. A draft expected a 400 on the
body of a request naming a booking that did not exist, and got a **404** —
`OwnershipGuard` answers before the controller's parameters are bound. That
ordering is correct: a caller who cannot see a resource should not be able to
probe its request schema. A test that wants to reach the validator needs a
resource the caller actually owns.

#### Verification

Nine new tests. `ErrorStatusContractTest` (6 unit) pins what each failure
answers. `RequestValidationIT` (5) proves it over real HTTP — necessary,
because a handler unit test cannot show that `@Valid` is wired, that the
validator is on the classpath, or that Spring raises before the controller
body runs. Adding `@Valid` to 110 parameters and never checking one over the
wire is exactly how the starter came to be a dependency nothing used.

**Verified able to fail:** removing `@Valid` from `createBooking` makes
`missingRequiredFieldIs400` return **404** — the null slot id travels all the
way to "slot not found". That is the old behaviour, and a fair summary of why
it was worth changing: the caller was told the slot did not exist when what
they had actually done was fail to name one.

**Tests: 349 unit + 57 integration, 0 failures.**


### 6y. Phase 5 (2026-09-02) — §0.2a 10 and 11, dented rather than closed

These two are programmes of work, not defects with a fix, and it would be
dishonest to tick them the way §6u–§6x are ticked. What follows is what
actually changed and what did not.

#### 11: the endpoints that grow forever are now bounded

`PageParams` gives a list endpoint an optional `page`/`size` with a default of
200 and a hard maximum of 500. Applied to the three that grow **monotonically
for the life of an account**: a user's notifications, a client's booking
history, a coach's booking history.

Two decisions worth keeping:

- **The bound applies by default, not on opt-in.** This is the whole point.
  Optional paging that every existing caller ignores bounds nothing at all, and
  the endpoint stays exactly as unbounded as it was — with the ticket closed.
  `PageParamsTest.boundApppliesWithoutTheCallerAskingForIt` is the test that
  exists to say so.
- **The response is still a plain array.** Same path, same method, same shape —
  so no frontend change, and the call surface (§6s) is untouched. The trade is
  that a caller wanting the 201st notification must ask for page 1; all three
  are ordered newest-first, so the default window is the part anyone looks at.

An absurd `size` is refused with 400 rather than quietly replaced with a
default, which is why this is not `@PageableDefault`: a caller asking for a
million rows has made a mistake and should be told (§6x's distinction).

**Not done, and deliberately:** the other ~104 list endpoints. Most are bounded
by the world — a gym's classes this week, a coach's open slots, whatever is
currently pending — and paginating them would add ceremony without removing
risk. The ones worth doing next, when data justifies it, are ratings per coach
or gym and penalty charges per party: they grow, but far more slowly than a
notification feed.

#### 10: the first tests of any business logic, and the honest score

| | Before the audit | Now |
|---|---|---|
| Test classes | 38 | 49 |
| Packages with any test | 10 of 33 | 14 of 33 |
| Business logic covered | none | booking creation, promo, loyalty, pricing, ratings, validation, scheduling |

The 38 classes this file complained about were **all** auth, money, QR or
concurrency. There are now tests for things a user does. Two new ones were
picked deliberately rather than for coverage:

- **`SessionPricingResolverTest`.** This class had no tests, which mattered
  more after §6u than before it: a booking's price used to arrive in the request
  body and now comes from here. Its gym fallback is the interesting part — an
  affiliated coach does not set their own price, and without the fallback they
  are unbookable with nothing in the UI to explain why.
- **`RatingAggregateServiceTest`.** It decides the number on a coach's profile
  and whether they get the 4.8 badge. Two properties are pinned that are not
  obvious from reading it: sessions and packages are **one pool** rather than a
  mean of two means (three package ratings must not outweigh thirty session
  ratings), and the badge boundary is **inclusive** — the coach sitting exactly
  on 4.8 is the one who will notice.

**Still untested, and this is the honest list:** `nutrition` (45 files, still
the largest package in the application), `workout`, `gym`, `pkg`, `schedule`,
`membership`, `reporting`, `admin`, `health`, `promo`, `reschedule`,
`workinghours`, `specialty`, `invitation`, `inquiry`, `classissue`,
`certification`, `referral`, `portfolio`, `appeal`, `platform`.

Nothing tests that a diet plan can be written, a class scheduled, or a package
bought. **Finding 10 stays open** and should stay open until that sentence is
false. What has changed is that it is no longer true that *nothing* about the
product is tested, and the two defects §6u found in `promo` and `loyalty` are
the standing argument for why the rest of the list matters.

**Tests at the end of §6y: 371 unit + 57 integration, 0 failures.**

---

### 6z. The second sweep fixed (2026-09-03) — §0.2b A, B and C

Three findings, done in the order §0.2b asked for: A because it is
deployment-blocking, C because it is one line and makes B's benefit visible, B
because it is the largest diff and the least urgent. They touch different
files and did not conflict.

**Tests: 376 unit + 58 integration, 0 failures** — five unit tests and one
integration test more than §6y left. Each was made to fail first, and the
numbers below are from those runs rather than from reasoning.

#### A. The timezone is now stated, and a deployment that disagrees will not start

Nothing anywhere named a zone. 150 `LocalDateTime.now()` calls and 105
`timestamp without time zone` columns meant "local time in whatever zone the JVM
happened to have", and that is correct right up to the moment the JVM's zone
changes — which is exactly what deploying to a UTC host does, silently, to every
penalty window, reminder, auto-completion cutoff, QR expiry and cash-confirm
window at once.

Two properties and one check:

```properties
# application.properties
fitlink.time-zone=${FITLINK_TIME_ZONE:Africa/Cairo}
spring.jackson.time-zone=${fitlink.time-zone}
```

`Africa/Cairo` is the default because every row already in `deeebb` was written
in it. Changing that value does not move the data, it reinterprets it — there is
no column that would tell you it happened.

`ProductionSafetyCheck` gained a fourth kind of question. The other five ask "is
this switch safe"; this one asks "does the deployment agree with itself", and
reports three separable disagreements: the zone is unstated, the JVM is in a
different one than the configuration says, or the JVM and Jackson are in
different ones. It compares `ZoneId.systemDefault()` against configuration
rather than hard-coding Cairo, so a second city is a configuration change.

`verify` gained a two-argument form taking the host zone, and the tests call
that. A check whose result depends on whose laptop runs it is not a check —
before this, `ProductionSafetyCheckTest` would have passed in Cairo and failed
in a UTC CI runner.

**Verified by booting, not by reasoning.** Under the `prod` profile with every
other required setting supplied:

| | |
|---|---|
| `TZ=UTC` | refuses, and the timezone is the *only* problem it lists: *"the JVM's default zone is 'UTC' but fitlink.time-zone says this deployment runs in 'Africa/Cairo' … would be answered about 3 hour(s) out. Set TZ=Africa/Cairo"* |
| `TZ=Africa/Cairo` | `Started FitlinkApplication in 7.028 seconds`, against the real `deeebb` |

Made to fail first: commenting out the one `verifyTimeZone` call fails 4 of the
5 new tests (the fifth is the positive "a second city is accepted" case, which
correctly passes either way).

**What this does not fix, said plainly.** Egypt observes DST again, so one local
hour a year does not exist and one happens twice, and a slot in that hour is
still ambiguous. Pinning makes the system *specified*, not *timezone-correct*.
The real answer is `timestamptz` and `Instant` for everything compared against
`now()` — a migration across 105 columns, worth doing deliberately if this ever
serves a second city, not worth drifting into. **The deployment consequence:
`TZ` is now a required environment variable. An instance without it does not
start.**

#### C. The N+1, and the number that says it is gone

One line:

```properties
spring.jpa.properties.hibernate.default_batch_fetch_size=50
```

`BookingServiceImpl.toResponse` turned out to walk **seven** lazy associations
per row, not the four §0.2b counted: client, that client's user, coach, the
coach's affiliated gym, the availability slot, the client package and the client
membership.

`ListQueryCountIT` measures it against a real Postgres, and asserts the property
rather than a number: **the query count must not grow with the row count.** Not
"a list costs at most K queries" — K depends on how many associations the mapper
touches today, so that test fails whenever somebody adds a field, which teaches
people to raise the number instead of looking at it.

| | 5 bookings | 20 bookings |
|---|---|---|
| before | 17 queries | 62 queries |
| after | 5 queries | 5 queries |

Three queries per row before; flat after. Extrapolated to §6y's page cap of 200,
that is roughly 600 queries a request becoming a handful. Every row is a
different client, so the client and user associations are genuinely distinct and
cannot pass by first-level cache hits.

Made to fail first: commenting the property out fails the test with the numbers
above.

`@EntityGraph` on specific queries is still the exact fix and is still available
for any endpoint that is slow *with* this on — but it is per-query work forever,
whereas this fixed every list in the application at once.

#### B. 82 foreign keys, 82 indexes

`phase_aq_foreign_key_indexes.sql`. Generated from `pg_constraint` rather than
typed — 82 hand-written index names would be wrong somewhere — with the
generating query kept in the file's header so the next person can re-derive it.
No generated name collided with an existing index; checked before writing.

Applied to `deeebb` and `fitlink_it`. Both now answer **0** to §0.2b B's
counting query and still hold 80 tables.

**The `EXPLAIN` in §0.2b B could not be reproduced as written, and this is worth
knowing.** `coach_ratings` holds four rows in `deeebb`, and on a four-row table
Postgres correctly prefers a sequential scan whether the index exists or not —
so re-running that query after the migration still shows `Seq Scan`, and would
have read as "the fix did nothing". The measurement was rebuilt at a size where
the plan is a real decision: a throwaway database restored from the baseline,
100,000 ratings across 500 coaches, `ANALYZE`, then the same query.

| | plan | buffers | time |
|---|---|---|---|
| before | `Seq Scan`, 99,800 rows removed by filter | 1,137 | 6.287 ms |
| after | `Bitmap Index Scan on idx_coach_ratings_coach_profile_id` | 205 | 0.283 ms |

Roughly 22× faster and 5.5× fewer buffers, on one of the 93 queries in
`src/main/java` that filter on one of these columns.

Plain `CREATE INDEX`, not `CONCURRENTLY`: nothing is deployed and every table is
small, so the brief lock costs nothing and the file stays runnable inside one
transaction. Against a database with real traffic, convert them — `CONCURRENTLY`
cannot run in a transaction block, so that version is 82 separate statements
with no `BEGIN`.

**The baseline was hand-patched, not re-dumped**, for the reason §6u learned: a
fresh `pg_dump` from Postgres 18 rewrites several hundred lines of
CHECK-constraint spelling and buries the real change. The 82 statements were
appended in the dump's own idiom, following the convention the `phase_an` and
`phase_ao` blocks already established at the end of that file. Re-verified the
way §2 asks — restored into an empty database and diffed against the phase-built
`fitlink_it`: 277 indexes and 702 columns on both, lists identical, 80 tables,
0 unindexed foreign keys.

#### What the three of them together were

§0.2b's closing note was right: an unindexed foreign key made each of the N+1's
per-row queries a sequential scan, on an endpoint that used to return every row.
Each alone was survivable. The three fixes are one line, one line and one
generated migration, and none of them changed a single line of application
logic.

---

### 6aa. The third sweep fixed (2026-09-03) — §0.2c 3, 1 and 2

Done in the order §0.2c ended with: **3** first because it was ten lines and
somebody had already written the hard part, then **1** because it is the only
one of the three a user can see, then **2**.

**Tests: 386 unit + 61 integration, 0 failures** — ten unit tests and three
integration tests more than §6z left. Each was made to fail first, by the
mutation named in its own javadoc.

#### 3. The sweeper that existed and was never called

`OAuthStateRepository.deleteExpiredBefore` was written, correct, and dead.
`OAuthStateSweeper` is what was missing: a `@Scheduled` every six hours, inside
`SchedulerLock` like every other job since §6w.

**The one decision worth recording is the retention window.** The obvious
implementation — delete everything past `expiresAt` — would be wrong.
`OAuthStateService.consume` looks a state up by hash *without* filtering on
`expiresAt` or `usedAt`, deliberately, so it can tell an expired state from a
replayed one from a fabricated one; those are three different answers when
somebody reports a connect that failed. Purging at the boundary turns every
timed-out connect into "that state never existed" — the less useful answer and
the more alarming one. So expired states are kept 24 hours first. The credential
is dead either way; the retention is for the diagnostic, not the state.

`OAuthStatePurgeIT` pins that: the interesting assertion is the one that says a
state which expired eleven minutes ago is **still there**.

#### 1. My Runs — Strava reaches a user for the first time

§0.2c 1 said the Strava integration had no UI. The gap was one layer deeper than
that: `ActivityFitnessProvider.fetchActivities` existed and documented itself as
"feeding the client's My Runs", and **nothing called it** — no service method, no
endpoint, no screen. Connect and disconnect were reachable; the runs were not.

What was added:

| Layer | |
|---|---|
| `FitnessDtos.ActivityResponse` | a DTO the controller owns, so the provider's internal shape cannot leak by default |
| `FitnessConnectionService.listActivities` | refreshes the token, calls the provider, sorts newest-first |
| `GET /api/fitness/{provider}/activities` | `?days=` clamped to [1, 365], rate-limited to 20 per 5 minutes |
| `src/components/MyRuns.tsx` | the section, inside My Progress |
| `client.runs.*` | 25 keys in English and Arabic |

**Nothing is stored.** There is no activities table and deliberately so: Strava
is the record of truth, an athlete can edit or delete a run there at any time,
and a local copy would start disagreeing with the app the user actually recorded
in — silently, and in the direction that makes this app look wrong. Storing them
would also mean holding fitness data at rest for a feature that only displays
it. The cost is a provider round trip per view, which is why the endpoint is
rate-limited harder than its neighbours: the quota being spent is the user's,
and they cannot see it happening.

**Three states are not "no runs"** — never connected, grant revoked, provider not
configured on this server — and an empty list expresses none of them. Each throws
a `ConflictException` with its own message, and `MyRuns` renders a different
prompt for each. `MyRunsActivityTest` pins all three; they are the assertions
worth having, not the happy path.

**The runs are not fetched until the connection is known.** `MyRuns` loads
`/connections` first and the runs section's `load` returns `null` until that says
there is something to fetch — `useSection` treats null as settled, not pending,
so the region renders its connect prompt instead of spinning. Otherwise every
client who has never used Strava would spend a provider request, on every visit
to My Progress, to be told something `/connections` already knew. Verified in the
browser: on a disconnected account the only call made is `/api/fitness/connections`.

**A bug found on the way.** The OAuth callback redirected to
`/client/connections` — a route the frontend has never had. It was written before
any UI existed, so a completed Strava connect would have landed on the app's
not-found page. It now returns to `/client/health`, where My Runs lives, and
`MyRuns` reads the `status` flag once, shows a toast, and strips it from the URL
so a refresh does not replay it.

**Where it lives, and why there.** Profile → My Progress, last section on the
page. Last because it is the only section that depends on an outside service: on
a deployment with no Strava credentials it renders nothing at all, and a section
that can vanish should not leave a hole in the middle of the page.

**Verified in the browser**, not only by tests: signed in as
`delivery-verify-client@example.test`, the section renders its empty state in
English and in Arabic with the layout mirrored, `/api/fitness/connections`
answers 200, `POST /api/fitness/STRAVA/connect` returns a real Strava consent URL
with a bound state, and the activities endpoint answers 409 *"Connect Strava to
see your runs."* rather than an empty list. The `backend-strava` entry in
`.claude/launch.json` is what made that possible — it boots with placeholder
Strava credentials so `isConfigured()` is true and the section renders; real keys
are still needed for an actual connect.

#### 2. A session now has an end, and dead ones are cleared

Two separate things, and it is worth keeping them apart because only one is a
security fix.

**The cap is the security half.** `authenticate` slid the 30-day expiry forward
on every request with nothing above it, so a token used at least once a month
never expired. A stolen token that is *being used* is exactly the token that kept
renewing itself. There is now
`fitlink.auth.session-absolute-ttl-days` (90), measured from `issuedAt` so
activity cannot postpone it, checked before the slide, and the slide is clamped
to it — an `expiresAt` past the cap would be a date the user reads on their own
device and that is not true.

> **Behaviour change:** every session ends 90 days after it was issued, however
> much it is used. Nobody is signed out today — the cap is longer than any
> session in `deeebb` — but it will start signing people out, and that is the
> intent.

**The sweep is housekeeping, and calling it a security fix would be wrong.**
`auth_sessions` had nothing that ever deleted a row. Those rows were never
*honoured* — `AuthSession.isLive` reads expiry off the clock, not a stored flag —
so removing them makes nothing safer; it stops the table growing for the life of
the deployment. §0.2.6 named two unbounded tables; this was the third, and the
only one whose rows are credentials, even spent ones. `AuthSessionSweeper` runs
daily and keeps dead sessions 30 days, because `revokedReason` is the only place
a suspension cascade writes itself down and it is the answer to "was I signed
out, or did something happen to my account".

**§0.2c 1's remaining half is now closed too** — see below.
#### The session screen, added after the rest (2026-09-03)

§6aa first shipped without this and said so. Closing it now, because the two
fixes above are both the *system* acting on its own clock and neither helps the
case the feature exists for: somebody who believes another person has their
password and needs the other sessions dead **now**, not in ninety days.

`ActiveSessions` sits on the client, coach and gym profile screens, between the
settings toggles and Sign Out — below the toggles so an ordinary visit does not
open with a security panel, above Sign Out because "where am I signed in" and
"sign me out" are one question.

Nothing was needed on the backend. `GET /api/auth/sessions` and
`POST /api/auth/logout-all` already existed, `/api/auth/**` is already `ANY`, and
`liveSessionsFor` was already there. The whole gap was a caller.

**Two decisions worth recording.**

*`logoutEverywhere` does not swallow its error, and `logout` does.* Ordinary
sign-out clears the device in front of you whatever the server said — worst case
is one stale row. This is somebody acting on a suspected compromise, and
clearing the local session while the revocation silently failed would show them
a login screen that means nothing: every other device still signed in, and no
way to know. So it awaits the call, lets the error reach the UI, and clears
local state only once the server has agreed.

*The device name is a crude string match, not a UA parser.* A parser is a
dependency and a maintenance burden for a string whose only job is helping
somebody recognise their own devices, and they are all wrong about something.
Anything unmatched falls through to "Unknown device" rather than a confident
mislabel — "Windows PC" on what was actually a phone is worse than admitting we
do not know. Order matters in the browser check: Edge and Opera both carry
"chrome", and Chrome carries "safari", so it goes most-specific first.

The IP is shown as *"Seen from …"* and never as a location. It is
client-influenced through `X-Forwarded-For` and the server records it without
deciding anything on it; rendering it as a place would invent a precision the
data does not have.

**Verified end to end in the browser**, and the verification found real evidence
for why the screen was needed: the test client had **three** live sessions —
this device, an earlier login from the My Runs verification, and one from
2026-09-02 with no user-agent at all — none of which anyone had been able to see
or end. Signing out of all devices returned the app to the welcome screen, and
signing back in showed **one** session. Also checked in Arabic, RTL, with the
date localised and the "only this device" copy correct once there was one.

**Admin is covered too, and a claim made here first was wrong.** This section
originally said the admin app had no sign-out anywhere. It does — bottom of
`pages/admin/Dashboard.tsx`, and it has all along. The sweep that "found" the
gap grepped `src/layouts/` and `src/components/` and a `pages/admin/Home.tsx`
that does not exist, and drew a conclusion from an absence it had not actually
looked for. The real gap was narrower and is now closed: `ActiveSessions` sits
above that Sign Out button, so an admin — the account most worth being able to
audit and cut off quickly — sees the same list as everyone else.

One rough edge, stated rather than hidden: the admin screens are English-only by
convention and hardcode their strings, while this component goes through `t()`.
Admins have no language toggle, so it only shows if an admin's browser has been
switched to Arabic on another account — one Arabic panel in an English screen.
Translated-but-inconsistent beats untranslated; worth knowing before someone
files it as a bug.

---

## 7. How this work was verified

386 backend unit tests cover identity rules, Google linking, token crypto,
OAuth state, password-reset exposure, the ownership rules, the waitlist offer
actions, role authorisation, the production configuration gate, the money
paths (conservation, escrow release, penalties, concurrency) and the QR
credential path (forgery, tampering, the verification state machine,
concurrent redemption). All of them run over mocks.

Sixty-one **integration** tests (§6m–§6t, plus §6u–§6aa; `./mvnw -Pit verify`)
run against a real Postgres and cover what the unit tests structurally cannot:
that the database primitives underneath the concurrency work actually hold, that
the ownership relationships resolve to the people they name (§6t), and — since
§6z — that a list endpoint's query count does not grow with its row count, which
is only measurable against a real Hibernate over a real database. Two scenarios
— idempotency and the payment webhook — go over real HTTP on a random port,
because a servlet filter that is never invoked proves nothing.

They are still **not** a general integration suite: no controller coverage
beyond those two, and no end-to-end authorisation test — `OwnershipRelationshipIT`
asks the ownership queries directly rather than driving a request through the
guard. And each one is written
so that reverting the fix it guards makes it fail — checked once for every
behavioural test in the suite. A test that cannot fail is worth nothing here.

One test reaches into the other repo. `FrontendCallSurfaceTest` (§6s) checks a
snapshot of every call the React app can make against the real `RolePolicy`,
which is the only way a build on this side can know whether a rule names the
right party. It is a snapshot, so it goes stale silently — `npm run
call-surface` in the frontend repo rewrites it, and the test's floors catch a
file that has fallen badly behind rather than one that is a screen or two out
of date.

**CI runs both suites** on every push to `backend`. The `frontend` branch has
two workflows of its own: `build.yml` typechecks and bundles
(`npm run build` is `tsc && vite build`, and tsconfig sets `noEmit`), and
`call-surface.yml` fails when the snapshot the backend tests against no longer
matches the app (§6s).

A green frontend build is a weaker signal than it looks. There are still no
frontend tests, `noUnusedLocals` and `noUnusedParameters` are both off so dead
code compiles, and nothing renders a component. The checks with teeth for the
frontend's behaviour live on the backend branch — the integration suite, and
`FrontendCallSurfaceTest` resolving every call these screens make through the
real `RolePolicy`.

There are still **no frontend tests**, so most verification beyond those is:
boot a second instance on 8081, drive it with `curl`/Python over the real HTTP
API, and assert against the database. For the frontend, drive the real UI in
the browser preview.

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
| Integration tests (real Postgres) | `src/test/java/com/example/fitlink/it` — `support/IntegrationTestBase` (context, truncate, the race helper), `support/Fixtures`, `support/NoBackgroundJobs`. `./mvnw -Pit verify`; see §6m |
| Provider seams | `com.example.fitlink.provider` — `payment` / `storage` / `email` / `sms`, plus `ProviderDefaults` (the auto-configuration that displaces a mock). **Nothing outside this package may name a concrete provider**, enforced by `ProviderSeamTest`. See §6r |
| Idempotency | `com.example.fitlink.common.idempotency` — `IdempotencyFilter` (HTTP), `IdempotencyService` (decision), `IdempotencyStore` (transactions). See §6q |

---

## 9. Working with the knowledge graph

Both repos have one; prefer the merged index:

```bash
graphify query "<question>" --graph /Users/deeebb/IdeaProjects/fitlink/graphify-out/merged-graph.json
```

The merge is a searchable index across both repos, **not** a connected call
graph — no edges cross the HTTP boundary, so `path "<frontend>" "<backend>"`
always fails. Grep the URL string to trace a call across it.

For the frontend → backend direction there is now something better than grep.
`src/test/resources/frontend-call-surface.json` is a machine-readable map of
every call the app makes: role, method, path, the screen it is reached from and
the `src/api/` function that issues it (§6s). It answers "who calls this
endpoint, and as what?" in one `jq`, which is the question grep is worst at:

```bash
jq -r '.[] | select(.path | test("availability")) | "\(.role) \(.method) \(.path)  <- \(.screen)"' \
   src/test/resources/frontend-call-surface.json
```

It is a snapshot, so trust it only as far as CI is green — the `call-surface`
workflow fails when it drifts.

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
