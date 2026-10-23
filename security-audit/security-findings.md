# FitLink — security findings (audit 2026-10-22)

Each finding: where it is, the boundary it breaks, what an attacker needs,
how it was reproduced, the fix, and the test that now holds it. Runtime
reproductions ran against an isolated instance (embedded server + throwaway
`fitlink_it` Postgres, synthetic accounts) through
`src/test/java/com/example/fitlink/it/security/SecurityAudit20261022ProbeIT.java`;
raw before/after output is in `baseline/probe-run-before-fix.log` and
`post-fix/probe-run-after-fix.log`.

Classification key: **Reproduced** = confirmed at runtime · **Code** =
confirmed by code/config, runtime not possible · **Partial** = runtime showed
part of the chain.

---

## SA-09 — Card sales recorded as paid with no charge · Critical · Code · *known: B2 / FL-02*

- **Where:** `BookingServiceImpl.createBooking`, `ClassRegistrationServiceImpl.register`, `ClientPackageServiceImpl.purchase`, `ClientMembershipServiceImpl.purchase`, `PenaltyController` (×3 pay-off endpoints). Only `MockPaymentProvider` exists.
- **Boundary:** payment integrity. A `VISA` purchase is saved `CONFIRMED` with a `HELD` payment; no provider is called. Penalty pay-off accepts any non-blank `paymobTransactionId` and clears the debt.
- **Attacker:** any client (any coach/gym for their penalties).
- **Impact in production:** every card sale is free; escrow holds money that does not exist and admin "Send" pays it out; penalties are cleared without payment. `ProductionSafetyCheck` did not stop a prod boot on the mock.
- **Fix (fail closed):** `payment/service/CardPaymentGate` — card sale refused (503) unless a gateway is configured or `fitlink.payments.allow-simulated=true` (dev only; prod boot already refuses it). Same rule Token purchases already followed. Free classes are not gated.
- **Not fixed (needs owner):** the real Paymob integration. When `isConfigured()` becomes true the gate opens, and **each path must then charge before recording** — the gate does not do that.
- **Tests:** `CardPaymentGateTest` (prod-like refuses, dev simulates, configured passes). Dev ITs still exercise card flows (simulation on).

## SA-04 — Gym hands a client's package to any coach in the system · High · Reproduced

- **Where:** `PATCH /api/client-packages/{id}/assign-coach` → `ClientPackageServiceImpl.assignCoach`.
- **Boundary:** cross-tenant authorization / health-data privacy. The guard admits the manager of the selling coach's gym; the service then accepted **any** `coachPackageId`, did not require the package to be awaiting assignment, and ignored type/size.
- **Attacker:** any gym manager whose coach has sold a package (gym accounts are admin-approved but sign-up is open).
- **Impact:** the chosen coach becomes the package's coach → read **and write** access to the client's profile, health notes, metrics, progress, plans, and the package conversation; the selling coach and gym lose it; later earnings follow the new coach.
- **Reproduction:** assign a "Random coach" package to another gym's coach → `200`; that coach reads the client's health notes → `200`.
- **Fix:** only while `coachAssignmentPending`; the new coach must be affiliated with the same gym and sellable; the package must match type, delivery, sessions and duration.
- **After:** foreign → `409`, own gym coach → `200`, re-assign → `409`, foreign coach reads health notes → `404`.

## SA-10 — Framework stack with published advisories · High · Code

- **Where:** `pom.xml` parent `spring-boot-starter-parent 3.4.1` (Dec 2024; 3.4 OSS support ended) → tomcat-embed-core 10.1.34 (30 advisories, several CVSS ≥ 9), spring-webmvc 6.2.1, spring-security 6.4.2, jackson 2.18.2, postgresql 42.7.4, logback 1.5.12, json-smart 2.5.1.
- **Exploitability:** not individually proven here — many need non-default configuration (e.g. writable default servlet). Rated High because the remedy is routine and the exposure list is long.
- **Fix:** parent → **3.5.16**. Result in `verification-report.md`.

## SA-02 — Gym creates a class taught by any coach · Medium · Reproduced

- **Where:** `POST /api/gyms/{gymId}/classes` → `ClassScheduleServiceImpl.createClass`. `assignCoach` checked affiliation; creation did not. `coachAssignmentStatus = PENDING` ("coach must accept") is written but **never read** anywhere.
- **Impact:** a class sold at once under the name of a coach who is not employed by the gym (or pending approval, or suspended); while it is upcoming, that coach reads every registrant's client record (`clientsInClassesTaught`).
- **Reproduction:** foreign coach → `201`; registrant profile read by that coach → `200`.
- **Fix:** same affiliation + `ApprovalGate.requireSellable` as `assignCoach`. **After:** `409`; own coach `201`.
- **Open (owner):** decide whether a coach's acceptance should gate sale/access; today the status is decorative.

## SA-03 — Gym moves a booking onto any coach's calendar · Medium · Reproduced

- **Where:** `PATCH /api/bookings/{id}/reassign-coach` → `BookingServiceImpl.reassignCoach`.
- **Impact:** a pending "random coach" booking (and its payment) placed on any coach with a free slot at that hour, without that coach's gym or consent.
- **Fix:** new coach must share the booking coach's gym. **Before** `200` → **after** `409`; own coach `200`.

## SA-01 — Anyone can lock anyone out of signing in · Medium · Reproduced

- **Where:** `POST /api/auth/forgot-password` recorded a failure in the **login** per-account bucket.
- **Attacker:** anonymous, knows the email. Six requests per 15 minutes keep the account locked indefinitely, from rotating addresses.
- **Reproduction:** 6 reset requests, then the owner's correct password → `429`.
- **Fix:** `LoginRateLimiter.checkAndRecordResetRequest` — reset requests limited in their own buckets (same limits). **After:** `200`.
- **Residual (by design, Info SA-17):** five *wrong passwords* still lock the owner for 15 minutes — the price of the per-account limit; consider progressive delays or CAPTCHA before launch.
- **Tests:** `ResetRequestThrottleTest` (both directions), probe SA-01.

## SA-06 — Chunked request bodies skip the size cap · Medium · Reproduced

- **Where:** `RequestSizeLimitFilter` checked only `Content-Length`.
- **Impact:** an anonymous caller streams an arbitrarily large JSON body into memory on the public sign-up endpoints (memory exhaustion). Tested at 11 MB only — harmless, one request.
- **Fix:** bodies without a declared length are wrapped in a stream that throws past the ceiling; answered `413` by the filter or `GlobalExceptionHandler`.
- **Before** `409` (body fully parsed) → **after** `413`. **Tests:** `RequestSizeLimitFilterTest`, probe SA-06. A proxy limit is still recommended.

## SA-08 — Unvalidated gym map link rendered as a link · Medium · Partial

- **Where:** `googleMapsUrl` from anonymous `POST /api/gyms/register` and gym profile update; rendered as `<a href>` in `admin/Gyms.tsx` (approval queue), `coach/GymDetail.tsx`, `client/GymDetail.tsx`.
- **Chain:** React 18 renders `javascript:` hrefs verbatim; the bearer token is in `localStorage`. In-browser probe: a same-tab `javascript:` link read the token (**confirmed**); the app's actual `target="_blank" rel="noreferrer"` markup did **not** execute in the Chromium tested — protection was incidental and browser-dependent.
- **Fix (both layers):** backend `MapsLinkPolicy` (https Google Maps hosts only); frontend `safeExternalUrl` on all three links (covers rows saved earlier).
- **Tests:** `MapsLinkPolicyTest` (16 cases), `tests/security/safeUrl.test.ts`.

## SA-11 — iOS project synced to load its code from a dev host · Medium · Code

- **Where:** `ios/App/App/capacitor.config.json` (generated) had `server.url` = the dev tunnel, from `CAP_SERVER_URL` in `.env.ios.local`.
- **Impact:** an archive built now ships an app that downloads all its JavaScript from a development machine — whoever controls that host/tunnel controls the app; App Review 2.5.2.
- **Fix:** `npm run ios:release` (builds with `CAP_SERVER_URL` cleared, then checks) and `scripts/check-ios-release.mjs` (refuses `server.url`, `cleartext`, `allowNavigation`). Verified: dev config → exit 1, release build → exit 0.
- **Manual:** run `npm run ios:release` before every App Store archive (or add the check as an Xcode Release build phase).

## SA-05 — Invitation can carry another gym's position · Low · Reproduced

- `GymInvitationService.send` did not check `positionId` belonged to the inviting gym. Positions are public, so impact is mislabelling. **Fix:** 404 for a foreign position. **Before** `200` → **after** `404`.

## SA-13 — Admin creation applies no password policy · Low · Code

- `POST /api/auth/admin/admins` (admin-only) accepted any password and a blank email. **Fix:** signup password rule (`RegistrationValidator.requireStrongPassword`), email required.

## SA-14 — Password-reset tokens stored in plaintext · Low · Code

- A database read yielded live reset links. **Fix:** SHA-256 stored (fits the existing 64-char column; no migration); raw token only in the link. **Test:** `PasswordResetExposureTest.storesOnlyAHash`. Outstanding tokens issued before the change stop working (≤ 1 h; reset delivery is not configured anyway).

## SA-15 — Login timing reveals registered emails · Low · Code

- Unknown email returned before any BCrypt work. **Fix:** compare against a decoy hash. (Registration still says "already exists" — an accepted, ubiquitous enumeration path.)

## SA-12 — Dev DB password in git history is still the one in use · Low · Code

- Committed in `8c86876f` (2026-06-23) to the private repo; the local Postgres still uses it. **Manual:** change the local password and `application-local.properties`; never reuse it anywhere deployed. History rewrite not recommended (private repo, local-only credential).

## SA-07 — Google sign-in could not finish · Low (functional) · Reproduced

- `/api/auth/google/session` and `/google/link` are called by the signed-out app but were not public → `401`. **Fix:** added to the public list (each verifies the Google ID token — signature, issuer, expiry, audience — and `/link` also the password under the login limiter). **After:** a bad token → `409`.

## SA-16 — Bearer token in localStorage · Info

- Reachable by any script on the origin; no XSS sink was found. On iOS consider Keychain-backed storage.

## SA-17 — Rate limiting design notes · Info

- Per-account lockout (above). Per-address buckets use the remote address; behind Cloudflare/a load balancer, `server.tomcat.remoteip.internal-proxies` must list the proxy, or every user shares the proxy's address (one bucket of 20 failures). Limiters are in memory and per instance (known).

---

## Verified as not vulnerable (selection)

Session tokens (hashed, revocable, suspension-aware); route rules deny by
default; `OwnershipGuard` + `SessionOwnership` on all 44 body/query-id
endpoints except the four above; booking price server-side; package and
membership ownership on booking; loyalty and promo redemption locks;
messaging visibility; OAuth state single-use, bound to the completing user;
WHOOP HMAC with freshness; payment webhook signature + de-dup; R2 files
(purpose-fixed visibility, UUID keys, 15-min signed URLs, magic-byte and
pixel-bomb checks, metadata stripped); no raw entities serialised except
`Specialty`; national ID encrypted, revealed only to admin; no SQL injection
(all dynamic SQL is constants); SSE uses the header token.

## False positives

See `baseline/BASELINE-SUMMARY.md` §False positives.
