```
══════════════════════════════════════
       FITLINK PRODUCTION READINESS
══════════════════════════════════════

STATUS:
🔴 NOT PRODUCTION READY

READINESS:
59%

LAUNCH BLOCKERS:
4

CRITICAL ISSUES:
1

HIGH-PRIORITY ISSUES:
8

MEDIUM-PRIORITY ISSUES:
22

LOW-PRIORITY ISSUES:
19

MAJOR UNKNOWN RISKS:
7

RECOMMENDED ACTION:
Fix blockers (all four need owner action: gateway, email, legal, hosting)
══════════════════════════════════════
```

**Update 2026-09-30 (not a re-audit):** file storage now exists (Cloudflare R2, phase_bz) — FL-39 is
partly fixed, and uploads that had no validation (health-note PDFs, portfolio photos, penalty evidence,
hero slides) are now validated. Status, counts and percentage below are unchanged from 2026-09-18.

**Re-issued 2026-09-18, after remediation round 1** (uncommitted working tree on top of backend `8e8af1b` /
frontend `a6972fa`). The initial audit's text is kept below for the record; this section and the header
are the current state.

## Remediation round 1 — what changed

Every code blocker is fixed, tested against a real database, and **re-attacked by the Security agent**,
whose re-check found three more defects (RV-01..03) that are now fixed and verified too. The four
blockers left are all things the code cannot do by itself: a payment gateway, an email service, legal
documents, and somewhere to deploy.

| Blocker / issue | State | Evidence |
|---|---|---|
| B1 `POST /api/payments` mints credit | ✅ **Closed** — endpoint removed | `PaymentsEndpointProbeIT` |
| B3 client cancel of a paid session | ✅ **Closed** — 100% back >2 h, 50% inside 2 h; kept half held for admin Send (owner rule); cash still owes 50% | `ClientCancellationRefundIT`, `ReverifyMoneyProbeIT` |
| B4 class cancel lost the payment | ✅ **Closed** — same rule; mutation-checked | `ClientCancellationRefundIT` |
| B5 disputes by anyone; 5th report 500 | ✅ **Closed** — raiser from session, must be the buyer, after the visit; auto-suspension works | `DisputeAuthorshipIT` |
| B6 client directory PII | ✅ **Closed** — opted-out hidden, no DOB, phone only after a purchase from that coach/gym; approved coaches may read open clients' profile, health notes and progress (owner rule) | `ApprovalAndDirectoryIT`, `ReverifyProspectProbeIT` |
| FL-10 approval (now a blocker: sign-up is open) | ✅ **Closed** — pending coach can't publish, be booked, have packages bought, be assigned, browse clients, send introductions; pending gym can't browse clients | `ApprovalAndDirectoryIT` |
| RV-01 suspension paid out twice (found in re-check) | ✅ **Closed** — cascade reverses the payment; coach cancel refunds what was paid (promo over-refund) | `ReverifyMoneyProbeIT` R4 |
| RV-02 booking on another client's package (found in re-check) | ✅ **Closed** | `ReverifyBodyIdProbeIT` |
| FL-18 spoofable login/QR lockout | ✅ **Closed** — remote address only; `forward-headers-strategy=native`; flood keeps locks | `LoginThrottleProbeTest`, `ReverifyProxyIpProbeIT` |
| FL-40 negative class price · FL-42 appeal under another's id · FL-43 wrong 2 h copy (en+ar) | ✅ Closed | probes / copy |
| FL-20 check-in points uncapped | ⚪ **Accepted by owner** — probe disabled with the decision recorded | — |
| FL-17 health access after a cancelled booking | ⏳ Open — needs an owner decision | disabled probe |
| B2 card payments (Paymob) | ⏳ Open — owner: last feature before launch | — |
| B7 password-reset email · B8 legal/consent/deletion · B9 deployment | ⏳ Open — need owner action | — |

**Tests now:** 464 unit, 185 integration, 0 failures, 2 skipped by decision; frontend `tsc`, build and
28 tests clean; API call snapshot unchanged. **Green before and red now would have meant nothing** — the
new tests were confirmed to fail on the old code (probes observed failing in the first audit; the class
refund test was mutation-checked).

**Why 59%, and why still 🔴.** Security rises to ~85 and financial integrity to ~50 (the logic is sound
now; the gateway is not there), product to ~80, testing to ~70; operations and compliance are unchanged.
Four blockers remain, so the status cannot change, whatever the number says.

**New owner decisions surfaced by remediation** (answered — see the table below):
1. Clients are **open to coach inquiries by default**, so by default any approved coach can read their
   health notes and progress. The toggle's wording does not say so. Recommend: default to closed, or
   reword the toggle, before launch (Law 151 consent).
2. A single-use promo code stays used when its booking is cancelled.
3. If a gym cancels a class after a client cancelled late, the kept half can still be sent to the gym.
4. FL-17: should a cancelled booking keep giving a coach access to a client's data?
5. Deploy step: confirm the host's proxy address is inside Tomcat's default trusted `internal-proxies`,
   or set it — otherwise the lockouts see every user as one address.

### Owner answers to the round-1 questions (2026-09-18) — to implement next session

Recorded only; no code was changed for these. Each needs a test that fails on today's code first.

| # | Question | Owner answer | What it means for the code |
|---|---|---|---|
| 1 | Clients are open to coach inquiries by default, so any approved coach can read their health notes | **"no"** | Read as: health notes should **not** be visible by default. **Confirm before building** — the answer could also mean "no, leave it". If confirmed, either default `block_coach_inquiries` to closed for new clients, or split health-note visibility out of the inquiries setting. Existing clients' values need a decision too. |
| 2 | FL-17: does a cancelled booking keep giving a coach access to a client's data? | **Only a completed booking** | The coach↔client relationship in `OwnershipGuard.mayReachClient` should count COMPLETED bookings (not CONFIRMED or CANCELLED ones), plus packages as today. Check the effect on a coach preparing for an upcoming session (plan editor, session notes) before narrowing — those may need their own booking-scoped rule. Re-enable the `cancelledBookingStillGrantsHealthAccess` probe. |
| 3 | A single-use promo stays used when its booking is cancelled | **Admin decides the usage count** | Admin sets how many times each client may use a code (1, 2, 3, …). Uses per client already exist (`max_per_client`, `phase_ap`); make it the admin's setting in the promo form, and decide whether a cancelled booking gives a use back. |
| 4 | Gym cancels a class after a client's late cancel: may the kept half still go to the gym? | **Yes, if the class has no other participants** | In `QrPayoutService` (LATE_CANCELLATION), a class payment is sendable only if the class was not cancelled, **or** it was cancelled with no other registered participants. Otherwise refund the kept half to the client. |

---

**Initial audit — 2026-09-18.** Backend `8e8af1b`, frontend `a6972fa`. Discovery and audit only: no
application code, schema, API, authentication, authorization or business rule was changed to produce
this report. It is the owner-facing verdict; the evidence behind every line is in
[`docs/audit-2026-09-18/`](docs/audit-2026-09-18/) and the map of the system is
[PROJECT_ARCHITECTURE.md](PROJECT_ARCHITECTURE.md).

---

## Can I launch FitLink in production right now?

**No.**

FitLink looks finished, and most of it is. 87 of the 133 requirements in your three briefs are
implemented, a further 33 partly, and the earlier security work holds up under test: health notes,
private coach notes, QR passes, credit cash-out, admin payouts and cash confirmation all refused every
stranger we threw at them. Both test suites are green (461 unit, 142 integration).

But four things stop a launch outright, and they are all about money or trust:

1. **Anyone can create money.** A client can mark any unpaid booking as "paid" through an API call no
   screen uses. The coach is credited at once and can cash out. Proven by a test against a real
   database: the coach's balance went from 0 to 500 EGP with nothing paid.
2. **Card payments are not real.** There is no payment gateway. A "card" booking is taken on trust, the
   "held" money was never collected, and admin's Send money would pay coaches out of nothing.
3. **Clients lose money when they cancel.** Cancelling a card- or credit-paid session refunds nothing
   (and inside 2 hours adds a 50% fee on top — 150% lost). Cancelling a class place loses the whole
   payment. Both contradict your brief ("free if more than 2 hours before").
4. **One client can file disputes against any coach's bookings,** and each counts toward the
   5-report automatic suspension. The only reason it has not suspended anyone in testing is that the
   suspension step itself crashes — a second bug.

Around those sit five more blockers that are not bugs but missing pieces: client phone numbers and
dates of birth are shown to every coach (including clients who opted out); password reset cannot send
its email, so a forgotten password is a lost account; there is no privacy policy, terms, health-data
consent or account deletion — and Egypt's data-protection law applies from **1 November 2026**; and
nothing is deployed, with no deployment pipeline, health check, migration process or rehearsed backup.

The encouraging part: the four code blockers are small, well-located fixes (most are a few lines plus a
test that already exists as a failing probe). The payment gateway, email, legal and deployment work is
larger but well understood.

**The one honest warning about the tests:** the suite is green *and* four money-losing bugs exist.
The tests concentrate on the perimeter and on concurrency, and almost none of your business rules
(cancellation refunds, reschedule limit, waitlist, strikes, points amounts) have a test. Passing tests
are not evidence of readiness here.

---

## How this audit was done

| Agent | Did | Evidence |
|---|---|---|
| Lead (orchestrator) | Architecture inventory; infrastructure, operations, tests, performance; verified every blocker against the code before accepting it | [PROJECT_ARCHITECTURE.md](PROJECT_ARCHITECTURE.md) |
| Security | Ran both suites; wrote **probe tests against a real Postgres** (in an isolated worktree) for payments, ~20 object-level boundaries, business-logic abuse, login throttling | [SECURITY_FINDINGS.md](docs/audit-2026-09-18/SECURITY_FINDINGS.md) · probes: `PaymentsEndpointProbeIT`, `ObjectBoundaryProbeIT`, `LoyaltyFarmingProbeIT`, `LoginThrottleProbeTest` |
| Product Owner | 133-row requirements matrix, every business-rule number checked in code | [PRODUCT_REQUIREMENTS_MATRIX.md](docs/audit-2026-09-18/PRODUCT_REQUIREMENTS_MATRIX.md) |
| UI/UX | Static audit of all 92 screens: states, destructive actions, a11y, contrast, i18n/RTL, dark mode; ran `tsc`, `npm test`, the i18n checker | [UIUX_FINDINGS.md](docs/audit-2026-09-18/UIUX_FINDINGS.md) |
| Marketing | Competitive and Egypt-market research, legal and app-store compliance | [MARKETING_GAP_ANALYSIS.md](docs/audit-2026-09-18/MARKETING_GAP_ANALYSIS.md) |

Cross-review: every CRITICAL and HIGH finding was checked by a second party. The Lead re-read the code
for each blocker; the Security agent reproduced the Product Owner's dispute and directory findings with
probes; the Product Owner confirmed the Lead's reading of the cancel path and settled the 2h/4h/6h
wording question in code. Two severities were changed in review: the dispute finding was raised
(PO rated it PRE-LAUNCH; it is a one-person suspension weapon once its crash is fixed), and the
git-history password was held at LOW once the repository was confirmed **private**.

**Not done in this pass, and why:** no signed-in browser testing (Claude may not type passwords; the
owner's Chrome is the route), no device or screen-reader testing, no load testing, nothing in
production (nothing is deployed). These are listed under unknown risks, not assumed fine.

---

## DO NOT LAUNCH UNTIL

Only genuine launch blockers. Each needs its verification to pass before it is closed.

### B1 · Anyone can mark a booking paid and mint coach credit — CRITICAL `FL-01`
- **Evidence:** `POST /api/payments` (`PaymentController` → `PaymentServiceImpl.pay`, lines ~60–104).
  The booking id is in the body, which `OwnershipGuard` never reads; the only check is "no payment row
  yet"; it records a COMPLETED payment with a client-typed transaction id and credits coach and gym
  immediately. `PaymentsEndpointProbeIT`: a stranger "paid" another client's cash booking (201, coach
  0 → 500 EGP); the booking's own client did the same and the coach cashed out via `/penalty/redeem`
  (200). No screen calls this endpoint.
- **Risk:** unlimited money creation by a client + coach pair or one person with two accounts; corrupts
  earnings; a stranger can force-settle anyone's booking.
- **Affected component:** payment API, earnings credit, credit redemption.
- **Required fix:** remove the endpoint (nothing uses it), or make it payment-provider-only. Confirm
  cash bookings cannot be settled any other way.
- **Verification required:** `PaymentsEndpointProbeIT` promoted into the suite and green; money
  conservation re-run.

### B2 · Card payments are simulated — CRITICAL `FL-02`
- **Evidence:** the only `PaymentProvider` is `MockPaymentProvider`; purchase paths never call it (only
  the webhook does). `createBooking` with `VISA` sets CONFIRMED and records a HELD payment with no card
  or provider reference; same for memberships, class places and penalty payoff. `ProductionSafetyCheck`
  does not check providers, so production boots on the mock.
- **Risk:** every card sale in production is free; "held" escrow is money that does not exist; admin
  Send money pays out real credit against it.
- **Affected component:** all six purchase paths, penalty payoff, escrow, payouts.
- **Required fix — owner decision first:** either (a) integrate Paymob (charge → provider reference →
  webhook confirms → only then HELD), following `PAYMENT_INTEGRATION_READINESS.md`; or (b) launch
  cash-only and **disable VISA server-side** until (a) is done. Either way add a production boot check
  that refuses the mock provider while VISA is enabled. Also get Paymob/counsel to confirm FitLink may
  hold client money (escrow) under Egyptian rules (MKT-009).
- **Verification required:** an IT proving a VISA purchase without a confirmed provider charge is
  refused; production-profile boot test with the mock present fails; one real sandbox charge end to end.
- **Update 2026-09-25 (FitLink Tokens, phase_bu):** cash is removed and My Credit is no longer spendable —
  a client pays **by card or with Tokens only**, and Tokens are themselves bought by card. **Option (b),
  cash-only, no longer exists: a real gateway is now required before any sale in production.** Token
  purchases are already gateway-first (PENDING until `verifyPayment` or the signed webhook confirms) and are
  refused when no provider is configured unless `fitlink.payments.allow-simulated=true`, which
  `ProductionSafetyCheck` refuses in prod. **Card purchases of sessions, classes, packages and memberships
  are still simulated** — that half of B2 is unchanged and still blocks launch.

### B3 · A client who cancels a paid session gets no refund, and pays 50% more if late — CRITICAL `FL-03`
- **Evidence:** `BookingServiceImpl.cancelBooking` (line ~427) never refunds a VISA/CREDIT payment
  (only `coachCancel` does); inside 2 h it additionally charges the 50% penalty.
  `ObjectBoundaryProbeIT`: early cancel refunded 0.00 and left 500 in escrow as HELD; late cancel left
  the client at −250 after paying 500.
- **Risk:** customers lose money on every cancellation; escrow grows with orphaned money (a cancelled
  booking's QR can never be scanned, so it can never be released); direct contradiction of the brief.
- **Required fix:** on client cancel of a prepaid booking, refund to in-app credit from escrow via the
  existing `reverseSplit` path — in full if > 2 h, keeping 50% if ≤ 2 h. **Owner question:** should
  the late fee be the withheld half of the payment (recommended; matches the brief) rather than a
  separate penalty?
- **Verification required:** probe tests green; `MoneyConservationTest` extended to the client-cancel
  path (it does not cover it today).

### B4 · A client who cancels a class place loses the whole payment — CRITICAL `FL-04`
- **Evidence:** `ClassRegistrationServiceImpl.cancel` (line 258) calls `refundClassPayment`, which takes
  the money back off the gym/coach and marks the payment REFUNDED, then **discards the refunded amount**
  — the three other callers (`ClassScheduleServiceImpl:261`, `DisputeServiceImpl:344`,
  `SuspensionCascadeService:122`) credit it to the client. Lead-verified by code; no test covers it.
- **Risk:** client money vanishes from the system on every class cancellation.
- **Required fix:** credit the refunded amount to the client (and apply the same 2 h / 50% rule as B3).
- **Verification required:** new IT for class cancel > 2 h and ≤ 2 h; money conservation holds.

### B5 · Anyone can file disputes against any coach, and 5 reports suspend them — HIGH `FL-05`
- **Evidence:** `POST /api/disputes` has role rule `ANY`; `DisputeServiceImpl.raise` takes `bookingId`
  and `raisedByUserId` from the body with no ownership, completion or payment check.
  `ObjectBoundaryProbeIT`: a stranger raised disputes on four other clients' bookings (all 201), coach
  report count reached 4. The 5th fails with a 500 (`LazyInitializationException` in
  `DisputeMapper.toResponse` after the suspension cascade) and rolls back — so **the "5 reports →
  suspended" rule has never worked**, and fixing that crash alone would turn this into a one-person
  suspension of any coach.
- **Required fix:** take the raiser from the session; require the caller to be the booking's client and
  the booking to be completed and paid; drop `raisedByUserId` from the DTO. Then fix the lazy-load and
  add an IT for the 5th report. Apply the same to the class/package/membership dispute routes and to
  penalty appeals (`FL-42`, same pattern).
- **Verification required:** probe green; new IT for the 5th-report suspension path.

### B6 · Client phone numbers and birth dates are shown to every coach — HIGH `FL-06`
- **Evidence:** `GET /api/clients/search` → `UserServiceImpl.searchClients` (lines 124–140) returns
  phone and date of birth for every client without an active package, and never reads the client's
  `blockCoachInquiries` opt-out. `ObjectBoundaryProbeIT` confirms, including for opted-out clients.
- **Risk:** personal-data exposure to any coach account (coach sign-up is open); breaches the client's
  own privacy choice; a live problem under Law 151/2020.
- **Required fix:** filter out opted-out clients; stop returning phone and DOB (return what a coach
  needs to send an introduction). **Owner question 3** confirms the exact fields.
- **Verification required:** probe green; call-surface regenerated if the DTO changes.

### B7 · Password reset cannot complete — HIGH `FL-07`
- **Evidence:** `EmailProvider` is `UnconfiguredEmailProvider`; reset tokens are deliberately never
  returned in responses (§6d). No SMS provider either.
- **Risk:** any user who forgets their password is locked out permanently, and support has no safe way
  to recover them.
- **Required fix:** implement one `EmailProvider` (transactional email service) — the reset flow is
  already built behind it.
- **Verification required:** a reset email received and used on staging.

### B8 · No privacy policy, terms, health-data consent or account deletion — HIGH `FL-08`
- **Evidence:** none exist in either repository (searched). Health notes, weight, steps, runs and
  photos are sensitive data under Egypt's Law 151/2020, which requires explicit consent and a licence;
  its executive regulations make compliance mandatory from **1 Nov 2026** (MKT-001–004; figures from
  law-firm summaries — **Egyptian counsel must confirm**). App stores also require a policy link and
  in-app account deletion.
- **Risk:** legal exposure (fines, and criminal liability for sensitive data), no contract behind the
  50% fee, penalties and suspensions; store rejection later.
- **Required fix:** Arabic + English privacy policy and terms, accepted at sign-up; explicit, revocable
  consent for health data; in-app account deletion that settles held money, credit and unpaid
  penalties first; the regulator licence / DPO / breach process (counsel).
- **Verification required:** counsel sign-off; deletion tested end to end with a balance and a held
  payment.

### B9 · Nothing is deployed and there is no safe way to deploy — HIGH `FL-09`
- **Evidence:** no Dockerfile, platform config or IaC in either repo; no CD or rollback; schema changes
  are hand-run SQL with no migration tool or version table; no health/readiness endpoint (no actuator);
  no metrics or alerts; backups would be the host's PITR and restore has never been rehearsed
  (`SECURITY_ARCHITECTURE.md` §5). The intended target (Railway + Neon + Cloudflare Pages) and a strong
  production boot gate (`ProductionSafetyCheck`) do exist.
- **Risk:** the first deploy is also the first time any of it runs; a bad schema change or data loss
  has no rehearsed recovery.
- **Required fix:** container/platform config for backend and frontend; a staging environment run with
  `role-guard=report` first (HANDOFF §0.3); a migration tool or at minimum a versioned, scripted
  migration step; a health endpoint; uptime + error alerting (Sentry is wired); one rehearsed restore.
- **Verification required:** staging deploy from CI; restore rehearsal documented; rollback exercised
  once.

---

## HIGH-priority issues that are not blockers (fix before launch)

| ID | Issue | Evidence | Source |
|---|---|---|---|
| FL-10 | Unapproved coach can publish slots and be booked (brief: approval before selling) | `AvailabilityServiceImpl.createSlot` 155–201 has no approval check; probe got 201 and a booking. **Becomes a blocker if coach sign-up is open at launch.** | SEC-005, PO-006 |
| FL-11 | Class registration can oversell the last place under concurrent buyers; accepts deactivated or past classes | `ClassRegistrationServiceImpl` 63, 113 — plain `findById`, no lock or version (race not yet proven by IT) | PO-009 |
| FL-12 | Switching off a sold membership tier locks existing members out of the gym | `QrHolderController` 87–89 refuses the entry pass; the delete message promises the opposite | PO-003 |
| FL-13 | Refusing cash is one tap with no confirmation — it cancels the booking and penalises the client | `PendingCashPayments.tsx` 51–63 (Lead-verified); same on package/membership rejects | UX-001 |
| FL-14 | If the price lookup fails, checkout proceeds showing "EGP 0.00" | `ConfirmBooking.tsx` 93, 216–238; `Pay.tsx` 68, 104 (server still sets the real price) | UX-002 |
| FL-15 | Nothing reaches a user outside the app — reminders, 30-min waitlist offers, cancellations and refunds are in-app rows only | SMS/email unconfigured, no push | MKT-010, PO-020 |

---

## How far is FitLink from production?

| Category | Status | Remaining issues | Launch blocking? |
|---|---|---|---|
| Features | 🟡 Mostly built | Map/nearby, gym & coach promo codes, 360 tours (storage), native health, online-session meeting link | No (except as noted) |
| Product requirements | 🟠 87 / 133 implemented, 33 partial, 6 missing | 21 PO findings, 16 owner questions | Yes — B3, B4 |
| Security | 🔴 | 1 critical, 5 high | Yes — B1, B5, B6 |
| Authentication | 🟡 | Reset can't send (B7); spoofable login throttle (FL-18); unthrottled sign-up (FL-19) | Yes — B7 |
| Authorization | 🟠 | Role layer solid and CI-checked; **ids in request bodies are unguarded** (B1, B5, FL-42) | Yes — B1, B5 |
| Backend | 🟡 | Clean structure, validation, error contract, idempotency on purchases | Via the bugs above |
| Frontend | 🟡 | No request timeout; 106 empty catch blocks, some hiding payment options | No |
| Database | 🟡 | Indexed, constraints + row locks; no migration tool; 4 unbounded tables | Via B9 |
| API | 🟡 | 330 endpoints, deny-by-default; 87 of 92 list endpoints unpaginated | No |
| Payments | 🔴 | No gateway (B2); minting (B1); refunds broken (B3, B4) | **Yes** |
| QR security | 🟢 | In-app only, signed, hashed, single use, device-bound passes, concurrency-tested; no "not before" time on session codes (FL-16) | No |
| Booking | 🟠 | Past sessions bookable via API; unapproved coaches bookable; class oversell | FL-10 conditional |
| Testing | 🟠 | Green but blind to the money bugs; business rules untested; no E2E | No (but see FL-27) |
| UI/UX | 🟡 | 2 high, 14 medium; destructive-action and price-display fixes | No |
| Accessibility | 🟡 | Dialog focus correct; unannounced payment choice; several contrast failures | No |
| Arabic/English | 🟡 | Keys complete; ~45 hard-coded English strings; server errors English-only | No |
| RTL/LTR | 🟢 | Logical CSS throughout, chevrons mirror | No |
| Light/Dark mode | 🟡 | 335 uses of colour classes that generate no CSS (bad borders in dark mode) | No |
| Performance | 🟡 | N+1 fixed and measured; no pagination; never load-tested | No |
| Reliability | 🟡 | Purchases idempotent, schedulers locked; other money actions not idempotent; no fetch timeout | No |
| Error handling | 🟡 | Consistent backend contract; frontend swallows errors | No |
| Monitoring | 🔴 | Sentry wired; no health check, metrics or alerts; audit trail is log lines | Via B9 |
| Infrastructure | 🔴 | Nothing deployed, no config in repo | **Yes — B9** |
| Deployment | 🔴 | No CD, rollback or migration step | **Yes — B9** |
| Data protection | 🔴 | Phone/DOB exposure (B6); no consent/policy/deletion (B8); health-note access outlives the relationship (FL-17) | **Yes** |
| Documentation | 🟢 | Unusually thorough (HANDOFF, security set, schema, maintenance) | No |

**What already works well and does not need rework:** deny-by-default role policy checked against the
frontend on every build; ownership on path ids; opaque hashed sessions with a 90-day cap and device
sign-out; QR redemption design; escrow release and refund concurrency; idempotent purchases; webhook
signature handling; request validation with plain-English messages; production boot gate; timezone
pinning; FK indexing; Arabic/RTL structure; brand and dark-mode tokens; back navigation; the
documentation itself.

---

## Production-readiness percentage — methodology

**50%.** Weighted by how much each area matters for a safe launch, scored on evidence (not on what
exists):

| Area | Weight | Score | Why |
|---|---|---|---|
| Product & features | 20% | 75 | 87/133 done, 33 partial |
| Security (authn, authz, data access) | 20% | 65 | Most boundaries proven; body-id class of bug open |
| Payments & financial integrity | 15% | 30 | No gateway; three money-losing/-creating bugs |
| Testing | 10% | 60 | Strong on perimeter/concurrency, blind on rules |
| UI/UX, a11y, i18n | 10% | 75 | Solid base, fixable issues |
| Infrastructure & operations | 15% | 15 | Designed, not built |
| Compliance & data protection | 10% | 20 | Nothing in place yet |

The percentage measures **distance**, not permission. Any open blocker keeps the status 🔴 regardless
of the number; with all nine closed and nothing new found, this would be roughly 80–85% and
🟡 "ready with conditions".

---

## Distance to launch

**Current state — production readiness: 50%.** Remaining: 4 critical, 11 high, 24 medium, 22 low.

**Launch blockers, in order:**
1. B1 — close `POST /api/payments` (effort LOW)
2. B3 + B4 — client cancellation refunds for sessions and classes (LOW–MEDIUM)
3. B5 — disputes taken from the session, plus the 5th-report crash (LOW)
4. B6 — client directory privacy (LOW)
5. B2 — Paymob (HIGH). The cash-only alternative went away with cash on 2026-09-25
6. B7 — transactional email for password reset (MEDIUM)
7. B8 — privacy policy, terms, consent, account deletion; counsel on Law 151 (MEDIUM, partly non-engineering)

**After these are fixed:** FL-10 coach approval gate · FL-11 class oversell · FL-12 switched-off tier ·
FL-13 cash-refusal confirmation · FL-14 zero-price checkout · FL-15 one out-of-app channel (web push or
WhatsApp/SMS) · FL-17 health-note access scope · FL-18/19/20 throttling and points farming · FL-27
tests for the brief's business rules.

**Last, immediately before launch:** B9 / FL-09 — deployable staging + production, migrations, health
check, alerts, restore rehearsal (MEDIUM–HIGH). **Owner decision 2026-09-23: it is deliberately last**,
after the pre-launch HIGHs, because paid hosting starts the day it is switched on and nothing is paid
for before there is something to launch — HANDOFF §0.0000. Still a launch blocker, and still the
riskiest item, because none of it has ever run.

**Safe non-blocking improvements:** pagination, request timeouts, swallowed errors, colour tokens,
hard-coded strings, contrast, the remaining product gaps (map, promo codes by gyms/coaches, 360 tours).

---

## Full backlog (unified, deduplicated)

Severity after cross-review. Source IDs point into the agent reports.

| ID | Sev | Launch | Title | Source |
|---|---|---|---|---|
| FL-01 | CRITICAL | BLOCKER | `POST /api/payments` mints redeemable coach credit | SEC-001 |
| FL-02 | CRITICAL | BLOCKER | Card payments simulated; prod boots on mock provider | SEC-002, PO-007, MKT-009 |
| FL-03 | CRITICAL | BLOCKER | Client cancel of paid session: no refund, +50% if late | SEC-003, PO-001 |
| FL-04 | CRITICAL | BLOCKER | Class cancel: client never credited | PO-002 |
| FL-05 | HIGH | BLOCKER | Disputes by anyone on any booking; 5th report crashes | SEC-004, PO-005 |
| FL-06 | HIGH | BLOCKER | Client directory leaks phone/DOB, ignores opt-out | SEC-006, PO-010 |
| FL-07 | HIGH | BLOCKER | Password reset cannot send | PO, MKT-011 |
| FL-08 | HIGH | BLOCKER | No privacy policy/terms/consent/account deletion (Law 151 from 1 Nov 2026) | MKT-001–004 |
| FL-09 | HIGH | BLOCKER | No deployment, migrations, health check, alerts, rehearsed restore | Lead |
| FL-10 | HIGH | PRE-LAUNCH* | Unapproved coach can sell slots (*blocker if sign-up open) | SEC-005, PO-006 |
| FL-11 | HIGH | PRE-LAUNCH | Class oversell race; past/deactivated classes accepted | PO-009 |
| FL-12 | HIGH | PRE-LAUNCH | Switched-off tier locks out existing members | PO-003 |
| FL-13 | HIGH | PRE-LAUNCH | One-tap cash refusal (cancels + penalises) | UX-001 |
| FL-14 | HIGH | PRE-LAUNCH | Checkout shows EGP 0.00 when price lookup fails | UX-002 |
| FL-15 | HIGH | PRE-LAUNCH | No out-of-app notifications | MKT-010, PO-020 |
| FL-16 | MEDIUM | PRE-LAUNCH | Session/class QR has no "not before" time | PO-013 |
| FL-17 | MEDIUM | PRE-LAUNCH | Health-note access survives cancelled relationships | SEC-007 |
| FL-18 | MEDIUM | PRE-LAUNCH | Login throttle keyed on spoofable header; flood clears lockouts | SEC-009 |
| FL-19 | MEDIUM | PRE-LAUNCH | Unthrottled, unverified sign-up → referral farming | SEC-011 |
| FL-20 | MEDIUM | PRE-LAUNCH | Gym check-in points uncapped per day | SEC-012 |
| FL-21 | MEDIUM | PRE-LAUNCH | No one-per-day cap on membership sessions; prepaid skips same-coach rule | PO-004 |
| FL-22 | MEDIUM | PRE-LAUNCH | Waitlist broadcasts to all, never re-offers | PO-008 |
| FL-23 | MEDIUM | PRE-LAUNCH | In-app credit pays only single sessions | PO-011 |
| FL-24 | MEDIUM | PRE-LAUNCH | Coach cancel: client not always notified | PO-015 |
| FL-25 | MEDIUM | PRE-LAUNCH | Class assignment accept/decline has no endpoint (dead end) | PO-017 |
| FL-26 | MEDIUM | PRE-LAUNCH | Past session bookable via API | PO-018 |
| FL-27 | MEDIUM | PRE-LAUNCH | Brief's business rules largely untested; green suite missed B1–B5 | PO-021, Lead |
| FL-28 | MEDIUM | PRE-LAUNCH | No request timeout / offline handling | UX-007 |
| FL-29 | MEDIUM | PRE-LAUNCH | Swallowed errors hide payment options and cash queue | UX-010 |
| FL-30 | MEDIUM | POST-LAUNCH | Non-purchase money actions lack idempotency keys | UX-003 |
| FL-31 | MEDIUM | PRE-LAUNCH | Reschedule approve charges on one tap; tiny buttons; English text | UX-004 |
| FL-32 | MEDIUM | POST-LAUNCH | Payment choice not announced; contrast failures | UX-011, UX-012 |
| FL-33 | MEDIUM | POST-LAUNCH | 335 uses of undefined colour classes | UX-016 |
| FL-34 | MEDIUM | PRE-LAUNCH | ~45 hard-coded English strings; server errors English-only; language only settable after sign-up | UX-009, 019, 021 |
| FL-35 | MEDIUM | PRE-LAUNCH | No metrics/alerts; audit trail is log lines | Lead |
| FL-36 | MEDIUM | POST-LAUNCH | 87 of 92 list endpoints unpaginated | Lead |
| FL-37 | MEDIUM | PRE-LAUNCH | Online sessions sold with no meeting link — add or hide for v1 | MKT-012 |
| FL-38 | MEDIUM | POST-LAUNCH | No map/nearby; gym/coach promo codes admin-only; 360 tours blocked. **2026-09-30:** map/nearby built (phase_by); tours no longer blocked on storage (phase_bz) but still untested | PO, UX-025, MKT-015 |
| FL-39 | MEDIUM | PRE-LAUNCH | Certificates approved as links — no file storage. **Storage built 2026-09-30 (phase_bz, Cloudflare R2, FILE_SECURITY §4a).** Coach sign-up capped at 5 per IP per hour; rejected certificates deleted after 30 days. Still open: malware scanning, production bucket pair + custom domain | HANDOFF §0.2, FILE_SECURITY §4a |
| FL-40 | LOW | POST-LAUNCH | Negative class price; non-affiliated coach on class | SEC-008 |
| FL-41 | LOW | PRE-LAUNCH | Old DB password in (private) git history — confirm not reused, rotate | SEC-010 |
| FL-42 | LOW | PRE-LAUNCH | Penalty appeal filed under body-supplied user id | SEC-013 |
| FL-43 | LOW | PRE-LAUNCH | English copy says 2 h where code enforces 4 h / 6 h | PO-014 |
| FL-44 | LOW | POST-LAUNCH | Package/membership ratings skip paid check and review cap | PO-016 |
| FL-45 | LOW | — | Alexandria not enforced anywhere (owner question) | PO-019 |
| FL-46 | LOW | — | Refused cash on package/membership charges no penalty (owner question) | PO-012 |
| FL-47 | LOW | POST-LAUNCH | 4 tables grow unbounded | HANDOFF §0.2 |
| FL-48 | LOW | POST-LAUNCH | Rate limits in-memory per instance (fine on one instance) | HANDOFF §0.2 |
| FL-49 | LOW | POST-LAUNCH | Token in localStorage, no CSP (no XSS sink found) | SEC-014 |
| FL-50…61 | LOW | POST-LAUNCH | 12 minor UI items (UX-008, 013–015, 017–018, 022–024, 026–028) | UIUX_FINDINGS |
| — | INFO | — | UX-029 | UIUX_FINDINGS |

Counts: CRITICAL 4 · HIGH 11 · MEDIUM 24 · LOW 22 · INFO 1.

---

## Major unknown risks

1. **Payment integration behaviour** — Paymob's real flows, failures, refunds and whether FitLink may
   hold client funds (escrow) are unverified.
2. **Legal** — the Law 151 licence timeline and obligations are from secondary sources; counsel needed.
3. **Ownership across the whole call surface** — ~20 boundaries were probed and held, and the class of
   bug that fails (ids in bodies) is now known, but the full frontend surface has not been driven
   through `OwnershipGuard` (HANDOFF §0.2 item 1). A sweep of every body-carried id is recommended.
4. **Never run in production** — first-deploy behaviour, restore, and the `role-guard=report` staging
   pass are all untested.
5. **No signed-in or device testing of the money screens** (Pay, ClassPay, PackagePay, ConfirmBooking,
   BookingConfirmed were skipped by the earlier UI pass), no screen reader, no throttled network.
6. **Native health plugins** have never executed (no Capacitor build).
7. **Load** — never measured; unpaginated lists will be the first to hurt.

---

## SAFE TO FIX POST-LAUNCH

Deliberately out of the launch path, to prevent scope creep:

- Pagination (FL-36), unbounded tables (FL-47), Redis-backed rate limits once there is a second instance (FL-48).
- Idempotency keys on non-purchase money actions (FL-30) — buttons already disable while submitting.
- Colour-class cleanup, contrast tweaks, announced payment choice (FL-32, FL-33) and the 12 minor UI items.
- Map / nearby view, gym- and coach-created promo codes and perks, 360° tours after file storage (FL-38).
- Apple Health / Health Connect and Sign in with Apple — only when the store build happens.
- Package/membership rating edge cases (FL-44), negative class price (FL-40), CSP (FL-49).
- Analytics, marketing opportunities in MARKETING_GAP_ANALYSIS (referral sharing links, public profile
  links, women-only filters, mobile-wallet payments after Paymob).
- A durable audit table (the log-line audit trail is adequate at launch if logs are retained).

---

## Owner decisions needed

Recorded decisions the code follows (please confirm, not bugs): admin Send money instead of release on
scan (2026-09-16) · points awarded on scan (2026-08-24) · earnings count only released money
(2026-09-17).

Open questions blocking a correct fix:
1. ~~**Launch with card payments (Paymob first) or cash-only first?** (B2)~~ Answered 2026-09-25: card + Tokens, no cash — Paymob is required
2. **Late cancel of a prepaid session: keep 50% of what was paid (recommended), or a separate penalty?** (B3)
3. **Coach client directory: which fields may a coach see?** (B6)
4. Coach sign-up open at launch, or invite-only? (decides whether FL-10 is a blocker)
5. Waitlist: one client at a time (brief) or everyone at once, first wins (code)? (FL-22)
6. Membership sessions capped at one per day, and should prepaid bookings obey one-per-coach-per-day? (FL-21)
7. Online sessions at launch: add a meeting link, or hide online for v1? (FL-37)
8. Should session/class QR codes open only N minutes before start? (FL-16)
9. Who may read a client's health notes, and for how long after the relationship ends? (FL-17)
10. Alexandria enforced at sign-up, or marketing only? (FL-45)

The Product Owner's full list of 16 is in the requirements matrix.

---

## YOUR NEXT STEPS

1. **Close `POST /api/payments`** — Priority CRITICAL · Security + Engineering · Verification required (probe → green).
2. **Decide: Paymob now, or cash-only launch with VISA disabled** — Priority CRITICAL · Owner + Product · then Engineering.
3. **Fix client cancellation refunds for sessions and classes** (after answering question 2) — CRITICAL · Engineering + Product · probes + money-conservation IT.
4. **Take dispute raisers from the session; fix the 5th-report crash; same for appeals** — HIGH · Security + Engineering · probe + new IT.
5. **Restrict the coach client directory** (after question 3) — HIGH · Security + Product · probe.
6. **Engage Egyptian counsel on Law 151 (deadline 1 Nov 2026); draft privacy policy, terms, health consent** — HIGH · Owner · counsel sign-off.
7. **Build account deletion and wire a transactional email provider** — HIGH · Engineering · staging test.
8. **Stand up staging: container config, migration step, health endpoint, alerts, run `role-guard=report`, rehearse a restore** — HIGH · Engineering/Ops.
9. **Pre-launch HIGHs: coach approval gate, class oversell lock, switched-off tier access, cash-refusal confirmation, zero-price checkout, one out-of-app notification channel** — HIGH · Engineering + UI/UX.
10. **Promote the four probe test classes into the suite and add tests for each brief rule** — MEDIUM · QA.
11. **Signed-in pass of the five money screens in your Chrome, en + ar + dark** — MEDIUM · UI/UX + owner.
12. **Everything under SAFE TO FIX POST-LAUNCH** — POST-LAUNCH · Product decides order.

---

## FINAL PRODUCTION DECISION (initial audit)

**Status (after remediation round 1):** 🔴 NOT PRODUCTION READY — 4 blockers, all needing owner action
(Paymob, transactional email, legal/consent/deletion, deployment). Every code blocker is closed and
re-verified.

**Status at the initial audit:** 🔴 NOT PRODUCTION READY

**Why (initial):** money can be created from nothing, card payments are not collected, clients lose money when
they cancel, one user can drive any coach toward suspension, client personal data is exposed to all
coaches, users cannot recover accounts, the legal basics for handling health data are absent, and there
is no deployment.

**Launch blockers:** B1–B9 above (FL-01 to FL-09).

**Required before launch:** B1–B9, plus the pre-launch HIGHs FL-10 to FL-15.

**Safe to defer:** the SAFE TO FIX POST-LAUNCH list.

**Major remaining risks:** the seven unknowns above — above all the payment integration and the legal
position.

**Verification completed:** unit 461/461 and integration 142/142 green on the current heads; frontend
`tsc` clean, `npm test` 28/28, i18n key parity; probe tests against real Postgres for payments, ~20
object boundaries, loyalty farming and login throttling; 133-row requirements matrix against code;
static UI audit of 92 screens; Lead re-verification of every blocker in code.

**Final evidence:** `docs/audit-2026-09-18/*`; probe tests in the Security agent's worktree
(`.claude/worktrees/agent-ac22f964cb8abddb8`, uncommitted) and copies in the session scratchpad.

This is the initial report. It will be re-issued after the blockers are fixed, re-tested,
cross-reviewed and regression-tested (section 38 of the brief); the percentage and status will be
recalculated from what is then verified, not from what was changed.
