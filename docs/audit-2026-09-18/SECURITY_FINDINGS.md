# FitLink security findings: Agent 2 (AppSec)

Audit date: 2026-09-18. Worktree at backend commit 8e8af1b. Phase: discovery and audit only. No production code was changed.
Probe tests live under `src/test/java/com/example/fitlink/it/security/` in the agent worktree and are copied to `scratchpad/security-probes/`.
Every probe asserts the **secure** behaviour, so a FAILING probe is evidence of a vulnerability.

## Index

| ID | Sev | Launch | Title | Proof |
|---|---|---|---|---|
| SEC-001 | CRITICAL | BLOCKER | `POST /api/payments`: any client marks any booking paid, which mints redeemable coach credit | PaymentsEndpointProbeIT (2 FAIL) |
| SEC-002 | HIGH | BLOCKER if card is live | "VISA" is trusted, there is no provider check, and prod boots with the mock provider | code + probe side-evidence |
| SEC-003 | HIGH | BLOCKER | Client cancel refunds nothing, orphans escrow, and a late cancel charges +50% on top | ObjectBoundaryProbeIT (2 FAIL) |
| SEC-004 | HIGH | BLOCKER | Any client disputes any booking, pumping reports toward auto-suspending any coach | ObjectBoundaryProbeIT (FAIL) |
| SEC-005 | HIGH | PRE-LAUNCH / BLOCKER if sign-up open | A PENDING coach can publish slots and be booked | ObjectBoundaryProbeIT (FAIL) |
| SEC-006 | HIGH | BLOCKER | Client directory leaks phone and DOB to any coach and ignores "block introductions" | ObjectBoundaryProbeIT (FAIL) |
| SEC-007 | MEDIUM | PRE-LAUNCH | A cancelled or expired relationship still grants health-note access | ObjectBoundaryProbeIT (FAIL) |
| SEC-008 | LOW | POST-LAUNCH | Negative class price; a non-affiliated coach can be put on a class | ObjectBoundaryProbeIT (FAIL) |
| SEC-009 | MEDIUM | PRE-LAUNCH | Login throttle keys on spoofable XFF; a key flood clears lockouts | LoginThrottleProbeTest (2 FAIL) |
| SEC-010 | LOW (HIGH if reused) | PRE-LAUNCH | Literal DB password in git history | git log (redacted) |
| SEC-011 | MEDIUM | PRE-LAUNCH | Unthrottled, unverified sign-up plus email/phone oracle lets referral points be farmed | code |
| SEC-012 | MEDIUM | PRE-LAUNCH | +10 points on every gym-entry scan, no daily cap | LoyaltyFarmingProbeIT (FAIL) |
| SEC-013 | LOW | POST-LAUNCH | Penalty appeal attributed to a body-supplied userId | code |
| SEC-014 | INFO | — | Token in localStorage, no frontend CSP (no XSS sink found) | code |

Counts: **CRITICAL 1 · HIGH 5 · MEDIUM 4 · LOW 3 · INFO 1**. Blockers: SEC-001, SEC-003, SEC-004, SEC-006, plus SEC-002 if card payments are live at launch.

## Baseline

| Suite | Result |
|---|---|
| Unit (`./mvnw -o test`, surefire) | **461 run, 0 failures, 0 errors, 0 skipped** |
| Integration (`-Pit verify`, failsafe, fitlink_it on 5434) | **142 run, 0 failures, 0 errors, 0 skipped** |

The first IT run failed with 142/142 errors. `ConfigPresenceCheck` refused to start the context: "Missing local configuration … spring.datasource.password". The worktree has no gitignored `application-local.properties`. CI sets `SPRING_DATASOURCE_PASSWORD`, and so did the rerun (a placeholder value, because the local Postgres uses trust auth). All 142 then passed. No secret was read.
Probe runs use the same command with `-Dit.test=<Probe>IT`.

---

## Findings

### SEC-001: Any client can mark any unpaid booking "paid" with no charge, which mints coach and gym credit that can be cashed out
- **Agent:** 2 (AppSec) · **Category:** Business logic / broken object-level authorization (BOLA) · **Affected feature:** Payments, earnings, credit redemption
- **Description:** `POST /api/payments` (`PaymentController.pay` → `PaymentServiceImpl.pay`, PaymentServiceImpl.java:60-104) takes `bookingId` from the request **body**. OwnershipGuard never reads bodies (its own javadoc says so), and neither the controller nor the service checks that the caller owns the booking. The only guard is "no payments row exists for this booking yet". The method then saves a `COMPLETED` payment carrying the caller-supplied `paymobTransactionId` and never contacts a gateway. `settlementStatus` defaults to `RELEASED` (Payment.java:120), and `creditCoachLedSplit` credits the coach and gym balances **immediately**, with no HELD escrow and no QR scan. A CASH booking that is still pending confirmation has no payment row, so it qualifies. The coach can then call `POST /api/coaches/{id}/penalty/redeem` (`redeemCoachCredit`), which zeroes the balance as a "paid out" redemption. That payout is simulated today, but it is the designed cash-out rail.
- **Role rule:** `RolePolicy` lists `POST /api/payments` as CLIENT-only before the `/api/payments/**` ANY family, so coach and gym tokens get 403. Any **client** token is accepted for **any** booking.
- **No frontend screen calls `paymentsApi.pay`** (it is defined only in `src/api/payments.ts`), so this endpoint is dead API surface that is still live.
- **Evidence:** `PaymentsEndpointProbeIT` (3 tests: 1 pass, 2 fail = vulnerable):
  - `coachAndGymAreRefusedByRole` PASS: coach 403, gym 403.
  - `strangerClientCannotPayAnotherClientsBooking` **FAIL**: an unrelated client posts `{bookingId, paymobTransactionId:"forged-by-stranger"}` against another client's CASH booking, gets `201 {"amount":500.00,"coachPayoutAmount":500.00,"status":"COMPLETED"}`, and the coach balance goes **0.00 → 500.00**.
  - `ownCashBookingCannotBeMarkedPaidWithoutMoney` **FAIL**: the booking's own client does the same. Coach 0.00 → 500.00, the client is debited 0.00, then coach `POST /penalty/redeem` returns `200 {"balance":0}` (paid out).
- **Impact:** Unlimited money creation. A colluding client and coach (or one person holding two accounts) books a cash slot, "pays" it for free, and the coach redeems. The attack repeats with every new booking. It also corrupts every earnings report, and the cash auto-confirm path becomes a no-op because a payment row now exists. A stranger can also force-settle someone else's booking.
- **Severity:** CRITICAL · **Priority:** P0 · **Launch criticality:** BLOCKER · **Confidence:** High (reproduced over HTTP against Postgres)
- **Recommended fix:** Delete the endpoint. Card money already flows through `createBooking` and the webhook. If it has to stay: pin the booking's client to the session with `sessionOwnership.requireOwnClientProfile`, refuse CASH and prepaid bookings, record the payment HELD, and only mark it COMPLETED from a verified `PaymentProvider.verifyPayment` or a webhook.
- **Status:** Open · **Assigned agent:** Backend · **Verification:** `PaymentsEndpointProbeIT` goes green. **Regression risk:** Low, because no screen uses the endpoint.

### SEC-002: Card and credit "payment" is never verified against a provider, and prod boots with the mock provider
- **Category:** Payments integrity / configuration · **Affected feature:** Booking checkout, class registration, package and membership purchase, penalty pay-off
- **Description:** `createBooking` with `paymentMethod: "VISA"` (the default when the field is omitted, `resolvePaymentMethod`, BookingServiceImpl.java:587-595) sets `paymentConfirmationStatus=CONFIRMED` and calls `recordSessionPayment(…, HELD)`, which credits platform escrow. There is no `PaymentProvider` call and no transaction reference. `PaymentProvider` is used only by `PaymentWebhookController`. `ProductionSafetyCheck` checks reset exposure, role-guard mode, HTTPS, CORS, ddl-auto, stack traces, the QR key and the timezone, but **not** the payment provider. `ProviderDefaults` installs `MockPaymentProvider` whenever no other bean exists, and `isConfigured()` returns false. **A production deploy therefore boots and sells "card" bookings that no card ever paid for.** Once the QR is scanned and the admin sends the payout, a coach or gym is credited with real-looking money. `PayPenaltyRequest.requireVisa` similarly accepts any `paymobTransactionId` string.
- **Evidence:** Code reading: BookingServiceImpl.java:251-326; ProviderDefaults.java:58-63; ProductionSafetyCheck.java (list of `problems.add` checks, no provider). Earlier docs acknowledge "no payment provider" (SECURITY_REVIEW §4.3), but **nothing stops a prod boot in that state**. Probe evidence: `LoyaltyFarmingProbeIT` bought a gym membership over HTTP with `{"paymentMethod":"VISA"}` and no card or provider reference: **201**. `ObjectBoundaryProbeIT.earlyCardCancelRefunds` created a VISA booking whose payment row is `COMPLETED/HELD`, with 500.00 credited to escrow and no charge anywhere.
- **Severity:** HIGH (a known, documented gap, but launch-relevant because nothing fails closed) · **Launch criticality:** BLOCKER *if launching with card payments enabled*. Otherwise PRE-LAUNCH, with card hidden. · **Confidence:** High
- **Recommended fix:** Make `ProductionSafetyCheck` refuse `prod` when `PaymentProvider.isConfigured()` is false. Until a provider exists, the server should refuse VISA as a booking, class, package, membership or penalty method, and keep CARD bookings PENDING until the webhook confirms them.

### SEC-003: A client who cancels a card or credit booking gets nothing back, the money stays in escrow, and a late cancel charges the 50% fee on top
- **Category:** Business logic / money integrity · **Affected feature:** Cancellations, refunds, escrow
- **Description:** `BookingServiceImpl.cancelBooking` (BookingServiceImpl.java:426-460) calls `penaltyService.chargeForLateBookingCancellation` and nothing else about money. It never calls `refundSessionPayment`, and it never returns the price to the client's credit. Only `coachCancelBooking` → `refundForCoachCancellation` refunds. So:
  - **Early cancel (>2 h, "free" per the requirements):** the client loses the whole price. The payment row stays `COMPLETED/HELD` and the platform escrow keeps the money, with nothing left to release it to.
  - **Late cancel (<2 h):** the client loses the whole price **and** is charged 50% again. `applyCharge` debits the client and credits the coach 250. The client's balance goes negative, which then blocks every new booking until they "pay" the penalty.
- **Evidence:** `ObjectBoundaryProbeIT`:
  - `earlyCardCancelRefunds` **FAIL**: VISA booking 30 days out, cancel returns 200. Client credit **0.00** (expected 500.00). Escrow stays at **500.00**, payment `COMPLETED/HELD`.
  - `lateCreditCancelChargesHalfOnly` **FAIL**: client credit 500, books with credit (500 → 0), start moved to +1 h, cancel returns 200. Client credit **-250.00** (expected +250.00), coach +250.00, escrow still 500.00. **The client paid 750 for a cancelled 500 session, and 500 sits orphaned in escrow.**
- **Is it security?** It is primarily a correctness defect, but it harms users financially, breaks money conservation (orphaned escrow), and contradicts the stated requirement ("> 2 h before start free; within 2 h = 50%"). Check with Product Owner whether a client-cancel refund was ever meant to be manual. Nothing in HANDOFF suggests so.
- **Severity:** HIGH · **Launch criticality:** BLOCKER (every paid client cancellation loses money) · **Confidence:** High
- **Recommended fix:** In `cancelBooking`, for VISA and CREDIT bookings: refund `amountPaidForBooking` minus the late fee to client credit through `refundPortionOfSessionPayment` (so a HELD payment is taken out of escrow). Charge the 50% out of the refund rather than as a separate debit. Add an IT asserting that client + coach + escrow sums are conserved.
- **Assigned:** Backend (payments) · **Regression risk:** Medium (touches the penalty ledger)

### SEC-004: Any client can raise a dispute (a "report") on any booking in the system and pump a coach's report count toward auto-suspension
- **Category:** BOLA (body-borne ids) · **Affected feature:** Problem reports, disputes, suspensions
- **Description:** `POST /api/disputes` (DisputeController.java:24 → `DisputeServiceImpl.raise`, :70-93) takes `bookingId` **and `raisedByUserId`** from the body. No ownership check exists: OwnershipGuard does not read bodies, and neither the controller nor the service verifies that the caller is the booking's client. It also does not check that the booking is completed or paid, or that its rating is ≤ 3 when no rating exists. Every dispute calls `incrementReportsAndMaybeAutoSuspend(booking.coach.user)`. Booking ids are sequential. One dispute is allowed per booking, so an attacker disputes five of the victim coach's bookings (any clients' bookings) to reach `AUTO_SUSPEND_THRESHOLD`. It also squats the one-dispute-per-booking slot, so the real client can no longer report that session. `raisedByUserId` lets the attacker attribute the report to anyone. The same `RaiseDisputeRequest.raisedByUserId` is trusted on the class, package and membership routes, although those routes pin the target id by path.
- **Evidence:** `ObjectBoundaryProbeIT.strangerCannotDisputeOthersBookingsOrSuspendCoach` **FAIL**. An unrelated client raised disputes #1–#4 on four other clients' bookings of one coach, each `201 {"status":"OPEN","amountPaid":500.00,"clientName":"IT client 3"…}`. The coach's `report_count` rose to 4. Dispute #5, the one that crosses the threshold, returned **500**: `LazyInitializationException … ClientProfile#6 - no session at DisputeMapper.toResponse(DisputeMapper.java:34) ← DisputeServiceImpl.raise(:92)`. The suspension cascade detaches the entity, so the whole transaction rolls back. The coach therefore stayed ACTIVE, **only because auto-suspension is itself broken**. This is a separate functional bug: the 5th report against anyone can never be recorded, so the "5 reports → suspended" rule never fires. **Fixing that bug without fixing this one turns the probe into a one-person, zero-cost suspension of any coach**, which also cascades into their bookings.
- **Severity:** HIGH · **Launch criticality:** BLOCKER · **Confidence:** High
- **Recommended fix:** Take the raiser from the session. Require the caller to be the booking's client (`bookingVisibleTo` is too wide, so use a client-only check) and require the booking to be COMPLETED and paid. Drop `raisedByUserId` from the DTO. Separately, fix the lazy-load in `raise` after the cascade and add an IT for the 5th-report path.
- **Regression risk:** Low

---

### SEC-005: Coach approval is not enforced for publishing slots or taking bookings
- **Category:** Authorization / approval bypass · **Affected feature:** Coach approval ("cannot open slots or sell packages until FitLink approval")
- **Description:** `ApprovalGate.requireApproved` is called for working hours, packages, diet and grocery plans, gym classes and membership tiers. It is **not** called by `AvailabilityServiceImpl.createSlot` (AvailabilityServiceImpl.java:153-200), by `PUT /api/coaches/{id}/pricing`, or by `BookingServiceImpl.createBooking`. A coach who registers (auto-signed-in, PENDING) can set prices, publish slots directly through `POST /api/coaches/{id}/availability`, and be booked and paid, all before admin review of their certificates.
- **Evidence:** `ObjectBoundaryProbeIT.pendingCoachCannotSell` **FAIL**. The coach was set to `approval_status='PENDING'`. `POST /api/coaches/{id}/availability` returned **201** (slot 1 created). A client `createBooking` against the pending coach's slot succeeded (**CREATED 1**). A first run also showed `PUT /api/coaches/{id}/pricing` → 200 for the pending coach.
- **Mitigation present:** whether search and listing hide pending coaches was not checked here; a direct slot or coach id still books.
- **Severity:** HIGH (marketplace-trust control required by the brief) · **Launch criticality:** PRE-LAUNCH (BLOCKER if coach sign-up is open at launch) · **Confidence:** High
- **Recommended fix:** `ApprovalGate.requireApproved(coach, "publish availability")` in `createSlot` and in pricing updates, plus a check in `createBooking` (and in package purchase and class assignment) that the coach, and the gym for gym-led sales, is APPROVED.

### SEC-006: The client directory hands every coach and gym the phone number and date of birth of every client, ignoring the "block introductions" preference
- **Category:** Data exposure (PII) / privacy control not enforced · **Affected feature:** Coach "browse clients" / introductions
- **Description:** `GET /api/clients/search` (role COACH_OR_GYM, no owner in the path so ownership cannot apply) returns `ClientDetailResponse{id, fullName, gender, dateOfBirth, phoneNumber, previousTrainers, trainingGyms}` for **every** client not on an active package (UserServiceImpl.java:124-143). `ClientProfile.blockCoachInquiries` is written by the profile update (UserServiceImpl.java:103) but **never read anywhere**: not in this search, and not when a coach sends an inquiry. The requirement says coaches browse "clients who allow introductions". Anyone can register as a coach with no approval needed for this endpoint, so the directory is effectively a phone-number and DOB scrape for any registrant.
- **Evidence:** `ObjectBoundaryProbeIT.clientDirectoryPrivacy` **FAIL**. The client was set to `block_coach_inquiries=true` with a phone and DOB. An unrelated, freshly minted coach got `200 [{"id":1,"fullName":"IT client 1","dateOfBirth":"1990-01-01","phoneNumber":"01000000000",…}]`. The same coach's `GET /api/clients/{id}` correctly returns 404, so the directory is the leak.
- **Severity:** HIGH (bulk PII to any self-registered account; Egyptian PDPL exposure) · **Launch criticality:** BLOCKER · **Confidence:** High
- **Recommended fix:** Filter `blockCoachInquiries = false` in the query, and return only id, first name, city and goals. Enforce the preference in `CoachInquiryService.send`. Restrict the directory to APPROVED coaches and gyms, and page and rate-limit it.

### SEC-007: A coach keeps access to a client's health notes and metrics forever after any booking, including a cancelled one
- **Category:** Authorization (relationship too broad) · **Affected feature:** Health notes (privacy-sensitive)
- **Description:** `OwnershipGuard.mayReachClient` admits a coach if `bookingsBetween > 0 || packagesBetween > 0` (AccessLinkRepository.java:41-56). Those queries count bookings and packages in **any** status and of any age. A booking the client cancelled immediately, or a package that expired years ago, grants permanent read access to health notes, metrics, and all other `GET /api/clients/{id}/**` data. The gym side is the same: any past membership, class registration, or booking with any of its affiliated coaches. A client also cannot revoke that access.
- **Evidence:** `ObjectBoundaryProbeIT.cancelledBookingStillGrantsHealthAccess` **FAIL**. The client booked (CASH) and cancelled, then wrote a MEDICAL note. The coach's `GET /api/clients/{id}/health/notes` returned **200** with that note. Control: `healthNotesPrivate` PASS (stranger client, unrelated coach, unrelated gym and the metrics route all 404; anonymous 401; a stranger's write 404).
- **Severity:** MEDIUM · **Launch criticality:** PRE-LAUNCH · **Confidence:** High
- **Recommended fix:** Restrict to live relationships: CONFIRMED or COMPLETED bookings within N days, or an active or recent package or membership. For health notes specifically, consider an explicit client opt-in per coach, per the requirement "appropriate coaches can read".

### SEC-008: Gyms can create classes with a negative price, and assign any coach (not just their own) to a class
- **Category:** Input validation / mass assignment · **Affected feature:** Gym classes
- **Description:** `CreateClassScheduleRequest.priceEgp` has no constraint, and `class_schedules.price_egp` has no CHECK (baseline_2026_08_30.sql:354). `ClassScheduleServiceImpl.createClass` (:69-73) accepts any `coachProfileId`, affiliated or not.
- **Evidence:** `ObjectBoundaryProbeIT.negativeClassPrice` **FAIL**: `POST /api/gyms/{id}/classes` with `priceEgp:-100` returned **201** `{"priceEgp":-100,…}`. The class with a non-affiliated coach also returned **201**. That coach has to accept (PENDING), which limits the damage. A registration at a negative price hits `chk_class_reg_price_non_negative`, so this is not a money leak today, just a 500 and a broken listing.
- **Severity:** LOW · **Launch criticality:** POST-LAUNCH · **Fix:** `@DecimalMin("0")` plus a DB CHECK. Require `coach.affiliatedGym == gym`, or the invitation flow.

### SEC-009: The login throttle keys on a spoofable X-Forwarded-For, and a key flood wipes every lockout
- **Category:** Authentication / brute force · **Affected feature:** Login, Google link, forgot-password throttling
- **Description:** (1) `SessionController.clientIp` returns the **leftmost** `X-Forwarded-For` value (SessionController.java:92-96). The client writes that value; Railway appends the real one on the right. Its own javadoc says the value is "never used to decide anything", yet `AuthController.rateLimited` and `PasswordReset` feed it to `LoginRateLimiter` as the per-address key. `server.tomcat.remoteip.*` in the prod profile fixes `getRemoteAddr()` but not this header read. So the 20-per-address bucket is bypassed by rotating a fake header, and the session list and audit log record attacker-chosen IPs. (2) `LoginRateLimiter.record` calls `failures.clear()` once the map exceeds 50,000 keys (LoginRateLimiter.java:92). With (1), about 25k junk failures from spoofed addresses clear **every** bucket, including a locked victim account, which then gets 5 fresh guesses.
- **Evidence:** `LoginThrottleProbeTest` (unit): `clientIpIsNotSpoofable` **FAIL**: `remoteAddr=203.0.113.9`, `XFF: 6.6.6.6, 203.0.113.9` → keyed as **6.6.6.6**. `keyFloodDoesNotClearLockout` **FAIL**: victim locked after 5 failures, then 25,001 spoofed failures → victim **no longer locked**. `accountLockEngages` PASS (control).
- **Mitigating:** BCrypt cost plus 5 guesses per ~25k requests keeps online guessing slow. The limiter is also in-memory and per-instance (known, SECURITY_REVIEW §4.4). Registration is not throttled at all (see SEC-011).
- **Severity:** MEDIUM · **Launch criticality:** PRE-LAUNCH · **Confidence:** High
- **Fix:** Use `request.getRemoteAddr()` (after RemoteIpValve), or the rightmost-untrusted XFF hop. Replace `clear()` with LRU eviction that never drops locked buckets. Redis before scaling out.

### SEC-010: A literal database password is in public-remote git history
- **Category:** Secrets management · **Evidence:** `git log --all -S"spring.datasource.password="` shows a literal value (redacted) added in `8c86876` (Sprint 1, `application.properties`) and repeated in `0ae46c9` (`BUGS.md`). It was removed from `application.properties` in `a5f5e25`. The current tree is clean: prod uses `${DATABASE_PASSWORD}`. Remote: `github.com/abdelrahman-eldeeb/fitlink`. **Whether that repo is public was not verified.** No other literal secrets were found; the `aX…` keys in history are the committed, deliberately worthless IT keys.
- The prior docs' claim that "application-local.properties was never committed" is true, but "the database password was in a committed file … none of that is true now" holds only for HEAD, not for history.
- **Severity:** LOW if the value is only the local dev Postgres password and is never reused; HIGH if it is reused anywhere (Neon, etc.) · **Launch criticality:** PRE-LAUNCH (a confirm-and-rotate action) · **Fix:** Confirm the value is not used by any deployed database, and rotate it regardless. Optionally purge history with `git filter-repo` if the repo is or will become public.

### SEC-011: Registration is unthrottled, unverified, and reveals whether an email or phone exists, so referral points can be farmed with throwaway accounts
- **Category:** Enumeration / abuse · **Affected feature:** Sign-up, referral, loyalty
- **Description:** `POST /api/auth/register/client|coach` and `/api/gyms/register` have no rate limit and no email or phone verification. `RegistrationValidator` answers "An account with this email already exists." and "This phone number is already registered." (RegistrationValidator.java:51,63). That is an enumeration oracle, while login is carefully written not to be one. `ReferralServiceImpl.applyReferralOnRegistration` (:53-78) awards the referrer **50 points per sign-up**, and the only guard is "not yourself (same profile id)". One person scripting sign-ups with `referralCode=<own>` farms unlimited points, which can be spent on perks through `/api/loyalty-perks/**`. Each farmed account also gets a single-use 15% WELCOME code.
- **Evidence:** Code reading (file:line above). Not probed over HTTP, because a probe would have to submit a password to the registration endpoint, which this audit's rules forbid. The limiter and referral code paths are straightforward.
- **Severity:** MEDIUM (perks are real value; the oracle alone is LOW) · **Launch criticality:** PRE-LAUNCH · **Fix:** Award referral points only after the referred account's first **paid, scanned** visit. Rate-limit registration per IP and device. Verify email or phone before awards. Return a generic registration conflict message, or accept a small, documented oracle.

### SEC-012: Loyalty points can be farmed with repeated gym-entry scans (+10 per scan, no daily cap), and the same holds for time-based package scans (+5)
- **Category:** Business logic / points abuse · **Affected feature:** Loyalty (requirement: "gym check-in 10")
- **Description:** `QrSettlementService.settleMembershipEntry` (:252-277) awards `awardForGymEntry` (+10) on **every** entry scan. The client can draw a fresh entry pass on demand (`POST /api/users/{u}/memberships/{m}/entry-pass`, each draw revoking the last), and nothing limits check-ins per day. `settlePackage` (:199-236) likewise awards +5 on every scan of a TIME_BASED package, whose scans consume nothing. The scanner must be the membership's gym or the package's coach, so this needs a colluding or careless desk, or one person who owns both a client and a coach or gym account. Points buy platform-funded perks.
- **Evidence:** `LoyaltyFarmingProbeIT.repeatedEntryScansDoNotFarmPoints` **FAIL**. The membership was bought with `paymentMethod:"VISA"` (201, no card involved: more SEC-002 evidence). Four draw-and-scan cycles by the gym in the same minute returned 200 each. Points went 35 → 45 → 55 → **65** (expected ≤ 35: 25 purchase + one 10-point check-in).
- **Severity:** MEDIUM · **Launch criticality:** PRE-LAUNCH · **Confidence:** High
- **Fix:** At most one entry reward per membership per calendar day (Africa/Cairo). No visit points for a time-based package more than once a day. Also rate-limit entry-pass draws.

### SEC-013: A penalty appeal is attributed to whatever `userId` the body names
- **Category:** Mass assignment / identity from request · **Evidence:** `PenaltyAppealServiceImpl.submit` loads `userRepository.findById(request.userId())` (PenaltyAppealServiceImpl.java:54). The route's `chargeId` is ownership-checked (`penaltyChargeVisibleTo`), but the appellant is not pinned to the session. Any party who can see the charge, for example the coach who was compensated, can file or pre-empt the appeal under the client's name. Same pattern as `RaiseDisputeRequest.raisedByUserId` (SEC-004). Code reading only, not probed.
- **Severity:** LOW · **Launch criticality:** POST-LAUNCH · **Fix:** Take the user from the session and drop `userId` from the DTO.

### SEC-014: The bearer token lives in `localStorage`, and the SPA ships no CSP (informational)
- **Evidence:** `fitlink--frontend/src/api/client.ts:29-35` (`fitlink_session_token`). There is no `_headers` or CSP meta in the frontend. No `dangerouslySetInnerHTML` or `eval` exists anywhere in `src/` (only `innerHTML = ''` to clear the Google button container). React escapes text. User-supplied URLs that reach `href`/`src` (`googleMapsUrl`, `coverImage`, profile images) are restricted to http/https server-side by `StoredUrlPolicy` (Gym.java:133-137, User.java:141, CoachProfile.java:153), so `javascript:` links are refused.
- **Severity:** INFO. XSS would have to come from a dependency. A 90-day bearer token in localStorage is the standard SPA trade-off, documented in SECURITY_ARCHITECTURE §1. **Recommendation:** add a Cloudflare Pages `_headers` CSP (`script-src 'self' https://accounts.google.com`) before launch.

---

## Notes for other agents (functional defects found in passing)
- **Auto-suspension after 5 reports never works.** The 5th `POST /api/disputes` against a provider fails with a 500 (`LazyInitializationException` in `DisputeMapper.toResponse:34` after `suspensionCascadeService.cascadeForUser`), and the whole transaction rolls back. See SEC-004's evidence. Fix it together with SEC-004, or it turns into a suspension weapon.
- `MockPaymentProvider` is `isConfigured()=false` but is still the bean prod gets (SEC-002).

## Existing tests: do they prove what they claim?
- **QrInAppRedemptionIT:** strong. It decodes the real PNG, and covers external readers, anonymous, client and admin scanners, the wrong gym or coach, body-supplied identity, replay, guess throttling, and the concurrent scan. I ran it green as part of the baseline. Screenshot and other-device reuse of *package and membership* passes rely on the 30 s TTL plus device binding (`deviceBindingBroken`); I did not re-probe that.
- **QrPayoutIT (21), EscrowReleaseConcurrencyIT, RefundConcurrencyIT, PaymentWebhookIT (7):** they prove their named properties against Postgres. However, **none of them exercises `POST /api/payments` or the client-cancel path**, which is where SEC-001 and SEC-003 live.
- **MoneyConservationTest (unit, mocks):** **false confidence by name.** It proves `reverseSplit` and release arithmetic conserve money. It does not cover `BookingServiceImpl.cancelBooking`, which leaves 500 orphaned in escrow and charges the client 750 for a 500 session (SEC-003). A conservation IT across *every* money-moving endpoint (sum of client + coach + gym + platform balances plus outstanding HELD) would have caught SEC-001 and SEC-003.
- **FrontendCallSurfaceTest / RolePolicyCoverageTest:** they prove role rules exist and match the frontend. They cannot see body-borne ids, and that is exactly where SEC-001, SEC-004 and SEC-013 are. **SECURITY_REVIEW §4.1 ranks the ownership gap as a *false-negative* risk ("features refused, not data exposed"). That is wrong for body-borne ids: SEC-001, SEC-004 and SEC-006 are false-positive exposures.**
- **OwnershipRelationshipIT (6):** it verifies that relationships resolve. It does not check that ended relationships stop granting access (SEC-007).

## (a) Prior-doc claims VERIFIED with a probe
| Claim | Probe (result) |
|---|---|
| Health notes/metrics unreadable by stranger client, unrelated coach, unrelated gym; anon 401 | `ObjectBoundaryProbeIT.healthNotesPrivate` PASS (404/404/404/404/401, stranger write 404) |
| Private session note readable/writable only by its coach | `sessionNotePrivate` PASS (other coach 404, client 403, other-coach write 404, owner 200) |
| Credit redemption pinned to owner (client/coach/gym) | `creditRedeemPinned` PASS (404/404/404, coach→client 403, balance intact) |
| Another user's QR passes unreachable; admin payouts admin-only | `passesAndPayoutsPinned` PASS (qr 404; payouts coach 403, anon 401; send-payout coach 403; disputes/open client 403) |
| Cash confirm/reject only by the booking's coach/gym | `cashConfirmPinned` PASS (other coach 404, other gym 404, client 403) |
| Suspension kills a live token on the next request | `suspendedTokenDies` PASS (200 → 401) |
| POST /api/payments not reachable by coach/gym role | `PaymentsEndpointProbeIT.coachAndGymAreRefusedByRole` PASS (403/403) |
| Per-account login lock engages, case-insensitive | `LoginThrottleProbeTest.accountLockEngages` PASS |
| Booking price is server-side (price manipulation closed) | existing `BookingPriceIT` green in baseline; code confirmed |
| Promo single-use / per-client caps / scope checks | code review of `PromoRedemptionServiceImpl.checkEligible` + existing `PromoRedemptionConcurrencyIT` green |
| Session token: 32 bytes SecureRandom, SHA-256 at rest, 90-day absolute cap, slide ≤ cap | code review AuthSessionService.java + `SessionLifetimeTest` green |

## (b) Claims / areas NOT verified (ran out of scope or need a real deployment)
- The prod-profile headers, HTTPS redirect and CORS lockdown under a real proxy (only code-reviewed, no probe).
- Package/membership pass device binding against a screenshot on another device, and the 30 s rotation; wrong-session and outside-time-window QR checks beyond what `QrInAppRedemptionIT` covers.
- Waitlist offer manipulation, reschedule-count bypass (max 2), class capacity under a race (`BookingSlotConcurrencyIT` covers coach slots only).
- `reassignCoach` accepting a non-affiliated coach (BookingServiceImpl.java:394-425 has no affiliation check; the ownership path is gym-scoped): code reading only.
- Refund after payout: a dispute resolved after the coach redeemed drives the coach negative, so the platform carries the loss. This is by design (ledger); not probed.
- Strava TokenCipher key strength and rotation in prod; StoredDocumentPolicy data-URL size and type sniffing (trusted from FILE_SECURITY.md, not re-probed).
- Whether the GitHub remote is public (affects SEC-010 severity).

## (c) Checked and found clean
- **SQL injection:** the only two native queries (AvailabilitySlotRepository.java:101-104, BookingRepository.java:66-73) are parameterised. No string-concatenated JPQL or JDBC in `src/main`.
- **Stored XSS:** no `dangerouslySetInnerHTML`. URL fields are scheme-restricted server-side (SEC-014).
- **SSRF:** no server-side fetch of user-supplied URLs was found. StoredUrlPolicy only validates. The OAuth callbacks go to fixed provider hosts.
- **Logging:** no log statement writes a token, password or QR token. `AuditLog` redacts by key and value shape. The failed-login email is a documented exception.
- **Error leakage:** the unhandled 500 in the SEC-004 probe returned the opaque `{"status":500,"error":"INTERNAL_ERROR","message":"Something went wrong."}`, with no stack trace.
- **Password hashing:** BCrypt (Spring default cost 10): acceptable. INFO: consider cost 12.
- **Admin surface:** `/api/admin/**` and `/api/auth/admin/**` are `hasRole(ADMIN)` in SecurityConfig. The probes confirmed coach 403 and anonymous 401.
- **CSRF:** not applicable (header bearer, stateless, `allowCredentials` off).
- **Revenue share:** the coach share is validated to 0..100 (CoachServiceImpl.java:185-189), plus a DB CHECK on `gym_revenue_share_percentage`. A gym cannot set >100% or a negative value.
- **Promo codes:** coach, gym and client scope checks, expiry, single-use and per-client caps are all enforced under a `FOR UPDATE` lock. Promo creation is admin-only (`/api/admin/promo-codes`). Product note: the requirement says gyms and coaches issue codes, but the code has admin-only creation, so flag it to the PO.
- **Referral self-referral** with the same profile is refused (but see SEC-011 for multi-account).
- **Secrets at HEAD:** clean. The prod properties use env references only.


## Re-verification 2026-09-18

Agent 2 adversarial re-check of the remediation in the main tree (uncommitted). Probes are add-only under `src/test/java/com/example/fitlink/it/security/`. Results are appended as each one lands.

### (1) Money in the new late-cancel and payout paths: `ReverifyMoneyProbeIT`
| Probe | Result | Observed |
|---|---|---|
| R1 late cancel (credit), admin sends twice | PASS | cancel 200. Client 250, send1 200 → coach 250, send2 **409**. Escrow 0, total 500. Payment `COMPLETED/RELEASED coach=250` |
| R2 late cancel of a promo booking (−100, paid 400) | PASS | escrow 400 → client 200, send 200 → coach 200, total 400. The promo stays redeemed (1). Single-use code burned on a cancelled booking: product call, not money |
| R3 client cancel after admin already RELEASED | PASS | coach clawed back 500 → 250, client 250, a send is 409, total 500 |
| R5 dispute on a late-cancelled booking | PASS | 409 "A problem can be reported once the session has taken place." |
| **R4 coach suspended with a future paid (card) booking, then admin Send** | **FAIL: money created** | After the cascade: payment still `COMPLETED/HELD`, client credit **500**, escrow **500**. The payout queue lists it as **LATE_CANCELLATION**. Admin send → **200**. Final: client 500 + coach 500 = **1000 out of a 500 payment** |

#### RV-01 (new, HIGH, BLOCKER): the suspension cascade refunds the client without reversing the payment, and the new LATE_CANCELLATION path then pays the suspended coach the full amount too
- `SuspensionCascadeService.cancelAndRefundBooking` (user/service/SuspensionCascadeService.java:79-98) sets the booking CANCELLED and calls `earningsCreditService.moveClient(client, booking.getPrice())`. It never calls `paymentService.refund*`, so the payment row stays `COMPLETED/HELD` and escrow keeps the 500. That alone already minted 500 before the remediation, because the client's refund comes from nowhere and the escrow is orphaned. It also credits `booking.price`, not the amount actually paid, which is wrong for promo bookings.
- `QrPayoutService.lateCancellation(payment)` treats **any** CANCELLED booking (or class registration) with a HELD payment as a late cancellation. Its javadoc claims "only a late cancel leaves one behind", and the cascade disproves that. So admin can **Send without a scan** and credits the suspended coach the full 500 as well.
- **Fix:** make the cascade use the same path as coach cancel (`refundForCoachCancellation`: refund 100% through `refundSessionPayment` and credit the returned figure). Make `lateCancellation` positive, not inferred: a flag or status written by `cancelBooking` / `ClassRegistrationServiceImpl.cancel` only, or `payment.coachPayoutAmount + gymPayoutAmount < amount` combined with the client cancel marker. Add R4 as a regression test.

### (2) The prospect-read rule: `ReverifyProspectProbeIT.prospectRuleIsNarrow` PASS (the rule holds)
The client is open to inquiries (the default) and has phone and DOB set. Observed statuses:
- **Approved coach, allowed by design:** `GET /api/clients/{id}` 200, `/health/notes` 200, `/health/metrics` 200. The detail body is `{"id","fullName","previousTrainers","trainingGyms"}`, with **no phone and no DOB**.
- **Approved coach, correctly closed:**
  - `POST` note returns 403, and `POST` annotation 404.
  - All 13 sibling `GET /api/clients/{id}/…` routes return 404: packages, memberships, class-registrations, my-ratings, inquiries, referral-summary, loyalty-redemptions, penalty/charges, penalty/balance, diet/plans, grocery/lists, workout-plan-requests, review-eligibility.
  - `/health`, `/health/notes/1` and `/health/metrics/extra` return 404, and `GET /api/bookings/client/{id}` returns 404.
- **Path tricks:** a trailing slash gives 404. `%2F`-encoded, `;x=1` matrix and `/packages;/health/notes` paths each get **400** from the firewall.
- **Other accounts:** pending coach 404, rejected coach 404, unrelated gym manager 404 on both notes and detail. Once the client opts out, the approved coach gets 404.
- **Directory:** a pending coach gets 409 (approval gate).
- **Inconclusive:** a prospect's `GET /api/health-metrics/{id}/annotations` returned 404. The metric id may not have parsed from the create response. Either way the result is fail-closed, not a leak.
- **RV-03 (LOW, new): a PENDING gym can read the client directory.** `searchClients` gates only coaches on approval. A self-registered, unapproved gym got `200 [{"id":1,"fullName":"IT client 1","previousTrainers":[],"trainingGyms":[]}]`: names, gender and training background, with no phone or DOB. Gym sign-up is public. **Fix:** `ApprovalGate.requireApproved(gym, …)` for GYM_MANAGER too.
- **Residual risk for the PO (not a bug):** `block_coach_inquiries` defaults to **false**. Under decision (c), **every** client's health notes and metrics are therefore readable by **any approved coach** unless the client finds and flips the opt-out. For health data under Egyptian PDPL, an opt-in (default closed), or at least disclosure at sign-up, is the safer default. Owner call.

### (3) Body-borne id sweep: `ReverifyBodyIdProbeIT`
Re-swept every `@RequestBody` DTO that carries a `*Id` field, against the remediated code:
- **Pinned or verified:** booking, package, membership and class-registration client (`requireOwnClientProfile`); rating DTOs (compared to the entity's client); diet and grocery `clientPackageId` (`DietPackageEligibility` returns "That package isn't one of yours"); class `clientMembershipId` (explicit owner check); membership on a booking (explicit owner check); reschedule (`requireOwnParty`); dispute raiser (dropped); penalty appeal (`requireOwnUserId`, code-read only); annotation coach (`requireOwnCoachProfile`).
- **RV-02 (HIGH, BLOCKER, new; missed in my first pass): `POST /api/bookings` accepts ANOTHER client's `clientPackageId`.** `ClientPackageServiceImpl.requireValidCredit(clientPackageId, online, coachId)` (pkg/service/ClientPackageServiceImpl.java:153-190) checks coach, confirmation, delivery mode, expiry and remaining sessions, but **never that the package belongs to the booking client**. The membership branch of the same method does check ownership. Probe `cannotSpendSomeoneElsesPackage` **FAIL**: the victim bought a 2000 EGP package (201, clientPackage 1). An unrelated client then posted `{"clientProfileId":<self>,"availabilitySlotId":…,"clientPackageId":1}` and got **201**: `{"clientProfileId":2,"price":0,"clientPackageId":1,"status":"CONFIRMED","paymentConfirmationStatus":"CONFIRMED"}`. That is a free session on someone else's package. Package ids are sequential. The attacker's booking also reserves one of the victim's sessions, and the coach's scan consumes it (`QrSettlementService.settleSession`). **Fix:** pass `clientId` into `requireValidCredit` and refuse a package where `cp.client.id != clientId`. Add the probe as a regression test.
- **Still open from before, by design or recorded:** class `coachProfileId` (a gym assigns any coach, now `requireSellable`; the coach still has to accept). Invitation `coachProfileId` (inviting is the point). `ReviewApplicationRequest` body ids (the route's `applicationId` is pinned).

### (4) `getRemoteAddr` under the prod proxy config: **the SEC-009 fix does not hold in prod**
- `ProxyClientIpProbeTest.remoteIpValveNotInstalledUnderFramework` FAIL (my hypothesis was wrong): with `forward-headers-strategy=framework` **plus** explicit `server.tomcat.remoteip.*`, Boot installs **both** `RemoteIpValve` and `ForwardedHeaderFilter`.
- `ProxyClientIpProbeTest.clientIpUnderForwardedHeaderFilter` **FAIL**: `ForwardedHeaderFilter` over `remoteAddr=100.64.0.2`, `XFF: 6.6.6.6, 203.0.113.9` → `getRemoteAddr()` = **6.6.6.6**. The filter takes the **leftmost** entry.
- `ReverifyProxyIpProbeIT.spoofedXffUnderProdConfig` **FAIL** (real embedded Tomcat and filter chain with the three prod properties): no XFF gives `127.0.0.1`. XFF `203.0.113.9` gives `203.0.113.9`. XFF `6.6.6.6, 203.0.113.9` gives **`6.6.6.6`**, and `7.7.7.7, …` gives **`7.7.7.7`**. So after the change to `getRemoteAddr()`, the login, reset and QR-scanner limiters and the session list **still key on an attacker-chosen value in prod**. The valve correctly peels the trusted hop, then leaves the attacker's entry in the header for the filter to promote. `LoginRateLimiter.evictHarmless` limits the key-flood half of SEC-009; the per-address bypass remains.
- **Fix:** set `server.forward-headers-strategy=native`. `ProductionSafetyCheck` only requires it to be non-blank, so native passes. That lets `RemoteIpValve` alone resolve the client right-to-left. Set `server.tomcat.remoteip.internal-proxies` (or `trusted-proxies`) to Railway's edge range explicitly rather than relying on the default private-range regex. Keep `X-Forwarded-Proto` via `protocol-header` so require-https still works. Re-run `ReverifyProxyIpProbeIT` with `native` to confirm (expected 203.0.113.9).

### Other observations (code reading, LOW, PO)
- **R2:** a single-use promo code stays burned when the booking is cancelled, even early at a 100% refund. That is a product call.
- **Gym cancels a class after a client late-cancelled:** `ClassScheduleServiceImpl.deactivate` skips non-REGISTERED places. The late canceller's kept 50% stays HELD and is sendable to the gym as LATE_CANCELLATION for a class the gym itself cancelled. The requirement ("gym cancels → full refund") arguably covers that client. PO call.

### Re-verification summary
| Item | Verdict |
|---|---|
| SEC-001 payments endpoint | Removed (code). The promoted `PaymentsEndpointProbeIT` in the main tree runs in the suite |
| SEC-003 client cancel refunds | **Fixed** for client cancel (R1, R2, R3, R5 pass). **But RV-01: the suspension cascade plus LATE_CANCELLATION send creates money (R4 FAIL: 1000 out of 500)** |
| SEC-004 disputes | Fixed (R5; `DisputeAuthorshipIT`) |
| SEC-005 approval | Fixed for coaches. RV-03: a pending **gym** can still browse the directory |
| SEC-006 directory | Fixed per decision (c). Default-open health reads flagged for the PO |
| SEC-009 client IP | **Not fixed in prod config** (X3 FAIL) |
| New | **RV-02: booking on another client's package (HIGH)** |

### Lead closure of the re-verification findings (2026-09-18)

| ID | Fix | Verified by |
|---|---|---|
| RV-01 | `SuspensionCascadeService.cancelAndRefundBooking` refunds by reversing the payment (`refundPortionOfSessionPayment`, 100%) and credits only what came back; `QrPayoutService.lateCancellation` now also requires the split to be partly reversed. Coach cancel likewise refunds what was paid, not the list price (promo bookings were over-refunded). | `ReverifyMoneyProbeIT` R1–R5 green |
| RV-02 | `ClientPackageService.requireValidCredit` takes the booking client and 404s any other client's package. | `ReverifyBodyIdProbeIT` green |
| RV-03 | `searchClients` gates a pending gym as it does a pending coach. | `ApprovalAndDirectoryIT.pendingGymCannotBrowseClients` |
| SEC-009 (prod) | `server.forward-headers-strategy=native` in `application-prod.properties`, so only RemoteIpValve resolves the client. Deploy step: confirm the host's proxy is inside Tomcat's default `internal-proxies`, or set it. | `ReverifyProxyIpProbeIT` (native) green |

Not promoted: `ProxyClientIpProbeTest` — it documented the old `framework` behaviour and exercised Spring's filter directly, so it would fail regardless of FitLink's configuration.
Left as owner decisions: health-note visibility defaults to open (clients are open to inquiries by default); a single-use promo stays burned when its booking is cancelled; a gym that cancels a class after a client's late cancel can still be sent the kept half.
Suite after closure: 464 unit, 185 integration, 0 failures, 2 skipped (FL-17 open, FL-20 accepted).
