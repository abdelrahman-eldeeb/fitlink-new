# QR settlement credentials — security model and threat analysis

## What this is not

This system does not make a QR code impossible to photograph, screenshot, share
or reprint. A QR code is a picture; any camera can copy it, and any claim to the
contrary would be false. Nothing in this document or the implementation should
be read as promising otherwise, and the product must not be described as
providing "uncopyable QR codes".

## What it is

**Copy-resistant, cryptographically signed, replay-protected credentials.** The
distinction the whole design rests on:

> Copying the *image* is trivial and unpreventable.
> Reusing the *credential* the image points at is what we make fail.

A photographed code is refused because the credential behind it has already been
spent, expired a minute ago, was revoked, or is being presented by somebody with
no claim on the transaction. The image is a pointer; every fact that decides
whether it works lives on the server.

## What a credential looks like

```
v1.<32 bytes CSPRNG, base64url>.<HMAC-SHA256 truncated to 128 bits, base64url>
```

That is the entire payload. It carries **no** booking id, user id, gym id,
amount, expiry, or name — nothing to read off a photograph, and nothing an
attacker could edit into something more useful. `SecureRandom` supplies the 256
bits of entropy; ids are never sequential and the database's own `id` column is
never exposed (`public_id` is a UUID).

**Storage.** Only `sha256(token)` is stored for lookup — the same reason
passwords are not stored in the clear. A second copy is kept under AES-GCM so
the holder's image can be redrawn; that copy is useless without the key, which
lives in `application-local.properties` (gitignored, overridden by environment
variables in deployment) and never in the database. No endpoint returns a token
as text: it is minted, hashed, encrypted and drawn into a PNG server-side, so no
live credential ever sits in browser memory.

**What the picture says** (since 2026-09-16): `FITLINK:REDEEM:v1:<token>` —
`QrPayload`. Not a URL. Until then the image encoded
`<frontend>/qr/<token>`, so the iPhone Camera app, Google Lens or any scanner
offered to open it, and the page it opened redeemed the code in whatever browser
held a coach or gym sign-in: a redemption path outside the app. The `/qr` routes
are gone and an external camera now shows a line of text with nothing to tap.
The envelope is public and is **not** the security boundary; the server is.

## Where a code can be redeemed — the in-app scanner

Added 2026-09-16. The only redemption path is:

```
Client: My passes → shows the code (30 s rotating pass, or a session/class code)
Coach or gym: Home → Scan Client QR (/coach/scan, /gym/scan)
  → camera inside the app → reads FITLINK:REDEEM:v1:…
  → POST /api/qr/verify { token: <the whole payload> }, bearer session
  → server: 401 without a session · 403 unless COACH or GYM_MANAGER
    · lockout check · unwrap payload · the checks below · consume atomically
  → result screen (nothing says "success" before the server does)
```

- **Who may scan is enforced twice on the server.** `RolePolicy` gives
  `POST /api/qr/verify` to `COACH_OR_GYM`, but `RoleGuard` waves every admin
  through and has a `report` mode that waves everyone through. So the controller
  also refuses any role but COACH and GYM_MANAGER with a 403 and audits it. A
  client and an admin both get 403; whether a code is theirs is never looked at.
- **Which gym or coach is scanning** is the session, never the body. Extra body
  fields (`gymId`, `coachId`, `scannerUserId`, `role`) are ignored — pinned by
  `QrInAppRedemptionIT.requestParametersAreIgnored`.
- **The relationship** is derived from the credential at scan time: a session's
  coach or that coach's gym; a class's gym or named coach; a package's coach or
  their gym; a membership's gym. Anyone else gets `NOT_AUTHORIZED` ("QR Cannot
  Be Redeemed Here") and the code stays live.
- **The scanner** (`fitlink--frontend/src/pages/qr/ScanClientQr.tsx`) asks for
  the camera only on that screen, stops it on a read, when the tab hides and
  when the screen is left, and handles denied, unavailable and revoked. Camera
  and decoding sit behind `src/lib/qrReader.ts`: today getUserMedia plus the
  native BarcodeDetector where it exists and jsQR where it does not (Safari and
  every iOS web view — including WKWebView inside a future store app).
- **Store build (not done, owner decision 2026-09-16).** FitLink is meant for
  the App Store and Google Play. When it is wrapped (Capacitor is the likely
  shell), add a native reader behind `QrReader` — e.g.
  `@capacitor-mlkit/barcode-scanning` — for native permissions, flashlight
  (WebKit exposes no torch control) and low-light decoding, and declare the iOS
  camera purpose string: `NSCameraUsageDescription` = "FitLink uses your camera
  to scan client QR codes for secure redemption." Android needs
  `android.permission.CAMERA`. Nothing on the server changes.

### Suspended coach or gym: the scanner and nothing else

Owner decision 2026-09-19. A suspended **coach or gym manager** still signs in
(a suspended client or admin does not — `AuthSessionService`), but the
principal is marked suspended and `SecurityConfig`'s last rule
(`SuspendedAccountAccess`) holds it to an allowlist, 403 for everything else:
`GET /api/auth/me`, `GET /api/auth/account-status`, `POST /api/auth/logout`,
`POST /api/auth/logout-all`, `GET /api/auth/sessions`, `POST /api/qr/verify`.
Enforced in the filter chain, not RoleGuard, so the report mode cannot open it.

At the scanner (`SuspendedScannerPolicy`) a suspended coach redeems only passes
for their own **live packages**, and a suspended gym only entry passes for its
own **live memberships** — live meaning paid (confirmed), not run out, a session
left, a coach assigned. Class codes, one-off session codes and a pending cash
purchase are refused (`SUSPENDED_PASSES_ONLY`) and left live. A redeemed pass
settles as usual: the client's points are the client's, and the money stays
HELD, unsendable as `PAYEE_SUSPENDED` until reinstatement. Reinstating needs no
new sign-in. `SuspendedStaffScannerOnlyIT`.

Owner decisions 2026-09-20 widen "package" (`SuspendedPackageWorkCarriesOnIT`):
- **A suspended gym also redeems its affiliated coaches' packages** — their
  package passes, on the same affiliation that lets any gym scan them. Money is
  paid per the stored split share by share: a coach in good standing can be sent
  their share, only the suspended gym's waits.
- **A package session's own code redeems too** — a booking drawn from a paid
  package, still CONFIRMED and not over, with the suspended coach (or, for a
  gym, a coach on its books). Suspending a coach no longer cancels those
  bookings (`SuspensionCascadeService`); one-off paid ones are still cancelled
  and refunded.
- The scanner is on (`scannerEnabled`) while any of the above exists: a live
  package or package booking (coach); a live membership, a live package of one
  of its coaches, or such a package booking (gym). Otherwise it is off
  (`SCANNER_DISABLED`).
- **A suspended gym assigns package sessions awaiting a coach.** Its session
  also reaches `GET /api/bookings/gym/*/pending-assignments`,
  `PATCH /api/bookings/*/reassign-coach`, `PATCH /api/bookings/*/confirm-assignment`
  and `GET /api/gyms/*/coaches` (gym only; OwnershipGuard still pins them). For
  a suspended caller the list shows package sessions only and the two writes
  refuse anything else (409); a package session may move into another coach's
  in-person slot even though in-person selling is paused
  (`SuspensionGate.requireSellable(slot, fromHeldPackage)`).

## Verification order, and why it is that order

0. **Scanner role** — a client or admin session is refused with 403 in the
   controller before anything else is read.
1. **Rate limit** — refused before any work happens, so a rejected attempt costs
   nothing. Includes the **invalid-scan lockout**: ten INVALID/REVOKED/
   NOT_AUTHORIZED refusals in ten minutes lock that scanner out (thirty per
   address). EXPIRED and ALREADY_USED do not count — a client with a stale
   screen causes them honestly, and a guess cannot.
1a. **Envelope** — anything that is not a `FITLINK:REDEEM:v1:` payload (a bare
   token, an old `/qr/` URL, a menu QR) is INVALID without a lookup.
2. **Signature** — arithmetic only. A forged or edited token never reaches the
   database. This is a denial-of-service guard and removes a timing signal.
3. **Existence** — lookup by hash.
4. **Revoked → used → expired** — state, cheapest and least revealing first.
5. **Scanner authorisation** — last, because it is the most informative.
5a. **Client in debt** (owner rule 2026-09-19) — a client whose credit balance
   is negative uses nothing they hold: the code is refused as `CLIENT_IN_DEBT`
   ("this client owes FitLink money", translated in the scanner app) and left
   live, so it works once the debt is paid or an appeal against the charge is
   approved. Asked only after step 5, so only the coach or gym the code is for
   ever learns it. Not counted towards the lockout. The holder side refuses the
   same client a pass or a code image (409 `OUTSTANDING_DEBT`).
5b. **Suspended scanner** (owner decision 2026-09-19) — see below. Before the
   envelope is read, a suspended scanner with no live package/membership client
   is refused `SCANNER_DISABLED`; after step 5, anything but such a pass is
   refused `SUSPENDED_PASSES_ONLY`. Both are audited `SCANNER_SUSPENDED`, leave
   the code live and do not count towards the lockout.
6. **Consume and settle**, in one transaction.
7. **Audit**, in a separate transaction so it survives the rollback it describes.

Everything that fails returns one of four messages: `QR CODE EXPIRED`,
`QR CODE ALREADY USED`, `INVALID QR CODE`, `QR CODE NOT AUTHORIZED` — plus the
debt refusal above, which only a legitimate scanner of a real code can reach. Revoked
collapses into `INVALID` deliberately — telling somebody their token was
"revoked" confirms it was real, which is worth knowing if you are testing stolen
codes. The real reason is written to the audit log and never returned.

---

## Threat analysis

| # | Threat | Mitigation implemented | Residual risk |
|---|---|---|---|
| 1 | **Screenshot** of the QR | Single-use consumption with an optimistic-lock (`@Version`) guard; 60 s TTL on entry passes, 15 min on settlement codes | A screenshot taken and used within the window, by an authorised scanner, before the holder uses it — i.e. an attacker standing at the same desk |
| 2 | **Photographing** someone's screen | Same as #1, plus scanner binding: the photographer cannot redeem it themselves, only an authorised coach/gym can | As #1 |
| 3 | **Sharing** the QR (sending it to a friend) | Entry passes rotate — the client's app mints a fresh one and revokes the previous, so the shared copy is stale before it arrives. Holder binding means the credential names one subject | A friend arriving inside the same 60 s with the code still unspent |
| 4 | **Cloning / reprinting** the code | Cloning reproduces the pointer, not the state. The clone and the original are the same credential and only one can be consumed | None beyond #1 |
| 5 | **Token replay** | `status` flips to `USED` inside the settling transaction; a second presentation returns `ALREADY_USED` and is flagged as a suspected replay | None |
| 6 | **Concurrent replay** (two scans at once) | `@Version` optimistic lock — the loser's UPDATE matches no row, the request fails closed rather than settling twice. Verified under test | None |
| 7 | **Token prediction** | 256 bits of `SecureRandom`. No sequential ids anywhere; `public_id` is a UUID and is not in the token at all | Cryptographically negligible |
| 8 | **Token modification** | HMAC-SHA256 over the payload, compared with `MessageDigest.isEqual` (constant time). Any edit fails before the database is touched | Requires the signing key |
| 8a | **External camera** (iPhone Camera, Google Lens, any third-party reader) | The image is `FITLINK:REDEEM:v1:<token>`, not a link — there is nothing to open, and no `/qr` page exists to open. Redemption needs a COACH or GYM_MANAGER session with a claim on the transaction | Anyone can read the text. Knowing it is useless without such a session, within the TTL, before the code is used |
| 9 | **Man-in-the-middle** | HTTPS/TLS in deployment; the token travels in a POST body, never a path or query string, so it stays out of access logs, browser history, proxy caches and `Referer` headers. Image responses are `no-store` | Dev runs on plain HTTP; prod refuses it (`require-https`, HSTS) — see Known gaps |
| 10 | **Database compromise** | Tokens stored only as SHA-256 hashes; the renderable copy is AES-GCM encrypted with a key held outside the database. A dump yields neither working credentials nor the ability to forge new ones (the HMAC key is also external) | An attacker with the database *and* both keys |
| 11 | **API abuse / automated scanning** | Three independent sliding-window rate limits — per token (10 / 5 min), per scanner (60 / min), per address (100 / min). Over-quota attempts still count, so hammering keeps the window full; plus an invalid-scan lockout — 10 guess-shaped refusals per scanner / 10 min, 30 per address (2026-09-16) | Per-instance only — see Known gaps |
| 12 | **Brute-force guessing** | #7 makes it hopeless; #2 means guesses never reach the database; #11 caps the rate; bursts of failures from one address raise an alert | None material |
| 13 | **Enumeration / oracle attacks** | Uniform refusal messages; `REVOKED` and "never existed" both return `INVALID`; the image endpoint returns "not found" rather than "not yours"; no endpoint lists or looks up credentials without presenting one | Timing differences between a signature failure and a database miss are not currently equalised |
| 14 | **Self-redemption** (client settles their own money) | The subject can never scan their own credential — checked explicitly and first | None |
| 15 | **Wrong-scanner redemption** | Authorised scanners are derived from the transaction at verify time (the coach, their affiliated gym's manager, or the class's gym), not frozen at issue. The scanner's identity now comes from their **session**, not from a `scannerUserId` they chose | None |
| 16 | **Stolen authenticated session** | Sessions are server-side rows: revocable instantly, individually or all at once. Revoked automatically on suspension and password change. Scan history, per-scanner rate limits and flagging make misuse visible | A stolen token works until noticed and revoked |
| 17 | **Device impersonation** | Credentials can be pinned to one named scanner (`authorized_scanner_user_id`) when required | No device attestation |
| 18 | **Insider abuse** (staff settling codes they were shown) | Every scan is attributed and permanently logged; the log is append-only (application never updates or deletes; `UPDATE`/`DELETE` revoked from `PUBLIC`); admins can revoke any credential | Detective, not preventive |
| 19 | **Impossible-travel / shared-code detection** | One credential presented from ≥2 distinct networks within 5 minutes raises an alert. **This is not geolocation** — there is no geo-IP database here, and pretending otherwise would be worse than saying so | Coarse; VPNs and carrier NAT both distort it |
| 20 | **SQL injection** | All access via JPA/Spring Data with bound parameters; no string-concatenated SQL anywhere in this feature | — |
| 21 | **XSS** | No credential is ever placed in the DOM — the image is a server-rendered PNG. The admin screen renders no `detail` field (the one place internal reasons appear) | Inherited app-wide risk |
| 22 | **CSRF** | Authentication is a bearer header, which browsers never attach to cross-site requests on their own. Sessions are STATELESS with no cookie to ride | None while auth stays header-based |
| 23 | **SSRF** | The feature makes no outbound requests | — |
| 24 | **Authorization bypass** | Deny-by-default (`anyRequest().authenticated()`); `/api/admin/**` and `/api/auth/admin/**` require ADMIN; `OwnershipGuard` pins every `{userId}`/`{clientProfileId}`/`{coachProfileId}`/`{gymId}` in a path to the session; since 2026-08-30 `RoleGuard` also refuses `POST /api/qr/verify` to a CLIENT outright, so a client cannot reach the scan endpoint at all; since 2026-09-16 the controller refuses every role but COACH and GYM_MANAGER itself (403), because RoleGuard lets admins through and has a report mode | Ownership not expressed in a path (e.g. a bare booking id) still needs service-level checks |

---

## What is actually verified, and what is asserted

Added 2026-08-30. Until then this document described a design; nothing in it was
covered by a test, and the concurrency row above already said "verified under
test" when no QR test existed. That claim is now true, and the rest of this
section is precise about which rows are backed by something that runs.

**Backed by tests** (`QrTokenServiceTest`, `QrVerificationRulesTest`,
`QrConcurrentRedemptionTest` — 49 cases):

| Rows | What the tests do |
|---|---|
| 5, 7, 8, 12 | Mint 1000 tokens and assert all distinct; reject a token signed with a different key; reject an edit at **every** character position; reject spliced MACs, truncation, version downgrade, and a sweep of malformed shapes — each returning the same uniform `false` |
| 2, 13 | Assert a forged token never reaches the database, so the MAC really is the gate in front of the lookup rather than a formality |
| 1, 5 | `ALREADY_USED` for a consumed credential; `EXPIRED` past its TTL; `REVOKED` after revocation |
| 6 | Eight threads racing one credential over 200 rounds: exactly one winner every round, and the loser gets `false` rather than an exception |
| 14, 15 | The holder cannot redeem their own credential; a stranger cannot; an unauthenticated scan cannot; the coach and their affiliated gym can; an **independent** coach's session admits no gym |
| 13 | The check order is pinned — revoked and expired are both reported ahead of not-authorised, so a refusal never tells an attacker whether they would otherwise have been allowed |

**One quirk the sweep turned up.** The MAC is 16 bytes, base64-encoded as 22
characters — 132 bits of alphabet carrying 128 bits of value. The final
character's low 4 bits are unused, so a few different last characters decode to
the identical MAC and `isAuthentic` accepts all of them. That is base64's
property, not a weakness in the signature: it does not help anyone produce a MAC
they do not already hold. It is also harmless here, because lookup is by exact
SHA-256 — a variant hashes to a row the database does not have and is refused
one step later, as `INVALID`. Recorded because it means **the token string is
not canonical**, and anyone hardening this further (rate-limiting per token, say,
or deduplicating scan events by token string) should canonicalise the encoding
rather than assume one credential is one string.

**Asserted but not tested.** Everything else in the table above is a design
claim supported by reading the code, not by anything that runs. In particular:

- **Row 6's guarantee lives in the database.** The suite has no Postgres, so the
  `@Version` conflict is *modelled* as a compare-and-set. What the test proves
  is that `consume()` is correct **given** optimistic locking — it treats the
  conflict as a lost race rather than an error, and does not decide on its own
  read of the status. That the version column behaves that way is Hibernate's
  and Postgres's job and nothing here checks it.
- **Rows 11, 18, 19** (rate limiting, audit trail, impossible-travel) have no
  tests at all.
- The TTLs in rows 1 and 3 are asserted; no test pins the actual 60 s / 15 min
  values.

**The payment half.** A scan that loses the redemption race must also not
release escrow. That is a separate guard —
`PaymentRepository.claimForRelease`, a conditional UPDATE added 2026-08-30
after a concurrency test caught the escrow release paying out 400.00 against a
200.00 payment. The two are the same problem on either side of the settlement,
and both are needed: consuming the credential once does not by itself stop a
second settlement attempt from a different route.

---

**The in-app scanner path, over HTTP against Postgres** (`QrInAppRedemptionIT`,
16 cases, 2026-09-16), plus `QrPayloadTest` (15) and `QrVerificationServiceTest`
(8): the image decodes to the payload and no URL (500 tokens); an external
reader's anonymous request is 401; a client and an admin are 403; a suspended
coach with no package clients is refused `SCANNER_DISABLED` (401 until
2026-09-19, see "Suspended coach or gym" above); another gym and another coach are refused and the code
survives; body fields naming the right gym/coach/role change nothing; replay
is ALREADY_USED; ten guesses lock a scanner out with one uniform refusal body,
per scanner, while honest EXPIRED/ALREADY_USED do not; the coach and the gym
racing six requests redeem exactly once (`use_count` 1); the raw token appears
in no log line and no audit field. The admin 403 was seen failing before the
controller check was added.

**A pass for what was bought before a suspension still draws** (owner,
2026-09-19: existing packages and memberships carry on). The package pass and
the gym-entry pass are listed in `SuspendedParties.EXEMPT`, so a client draws
and shows them for a package with a suspended coach or a membership with a
suspended gym. Only their own and still-live one — OwnershipGuard pins the
user, QrHolderController checks the holder and expiry — and nobody buys
anything new: the purchase routes stay checked (`ExistingPurchasesCarryOnIT`).

## Money: the scan makes it sendable, admin sends it

Owner decision, 2026-09-16. Until then a verified scan of a card/credit code
released the held money to the coach and gym on the spot. Now:

1. The client pays → the money sits in admin credit (`platform_account`),
   `settlement_status = HELD` on the payment (or membership).
2. The booked coach or gym scans the code in the app → the code is USED,
   attendance, the package session and loyalty points happen as before, and
   **no money moves**.
3. Admin → QR → **Send money** lists every held payout with its split and why it
   is or is not sendable (READY / NOT_SCANNED / SCANNER_NOT_BOOKED_ENTITY).
4. Admin presses Send → `POST /api/admin/payouts/{payments|memberships}/{id}/send`
   → the server re-checks, *at send time*, that a USED code for that booking,
   class place, package or membership was scanned by someone who is **now** a
   party (`QrCredentialService.scannedByBookedEntity`), then pays the stored
   split out of admin credit, once.

**What "scanned" means on the admin list.** USED is written in exactly one
place, `QrCredentialService.consume`, which only runs after a successful
`/api/qr/verify` — a COACH or GYM_MANAGER session with a claim on the
transaction. There is no admin, sweeper or cash path that marks a code USED.
Codes marked USED before 2026-09-16 were scanned through the old browser page;
the server cannot tell those apart, and no request can prove which app sent it.

**Exactly once.** Payments: `PaymentRepository.claimForRelease` (conditional
UPDATE). Memberships: `ClientMembershipRepository.claimForRelease`, the same
shape — the old in-scan membership release had no such guard. Six concurrent
sends pay once (`QrPayoutIT.concurrentSendsPayOnce`).

**Refunds while held.** Session, class and package refunds already came out of
escrow while HELD. A membership dispute refund used to debit the gym even while
the fee was still held — money the gym never had. It now debits admin credit
while HELD, and Send pays only the fee less that refund
(`QrPayoutIT.membershipSendsRemainderAfterRefund`, seen failing with the fix
reverted). Residual: a dispute resolved in the same instant as a send is not
serialised against it; both are admin actions.

**A late cancel's kept half, when the gym then cancels the class** (owner rule
2026-09-18). It stays sendable to the gym only if nobody else was still on the
class — no other REGISTERED or ATTENDED place when the gym cancelled; places
already cancelled by their holders do not count. Otherwise it is refunded to the
client out of admin credit, under the payment's row lock, and marked REFUNDED, so
it leaves Send money and the gym's waiting list and a racing Send loses the
claim (`LateCancellationFees`, `GymCancelAfterLateCancelIT`). Applies to gym
deactivation and the gym's suspension cascade. If admin had already sent it,
nothing is clawed back; `payment.lateCancellationFee.sentBeforeGymCancel` is
logged for admin to decide.

**A group session follows the class rule** (owner, 2026-09-18, round 2;
narrowed 2026-09-19). On a slot seating more than one, a late canceller's kept
half is refunded to them only when the coach calls the **whole** session off:
the coach cancels the last booking still on the slot (no other CONFIRMED or
COMPLETED booking left), or is suspended with one still on it. Cancelling one
of several clients forfeits nothing; cancelling them one by one forfeits on the
last; a last client who leaves on their own forfeits nothing. Two last cancels
at once take turns on the slot's row lock (`findByIdForUpdate`), so exactly one
of them sees nobody left. Same row lock on the payment, same idempotency
(`LateCancellationFees.onCoachCancellation` / `onCoachSuspension`,
`PaymentService.refundHeldLateCancellationFeeForBooking`,
`GroupSessionLateCancelIT`). A one-to-one slot is unchanged.

**Nothing is sent to a suspended coach or gym** (owner, round 2). Payments of
every kind, late-cancellation halves and memberships: a suspended party's share
stays HELD and turns back into READY / LATE_CANCELLATION on reinstatement
(`SuspendedPayeeSendIT`). **A split payment is sent share by share** (owner,
2026-09-19): with one side suspended, Send pays the other side's share now;
the row stays in the queue for the suspended share (`coachStatus` /
`gymStatus` = `PAYEE_SUSPENDED`, the sent one `SENT`) and is `PAYEE_SUSPENDED`
only when every share still held is a suspended one, which is when Send is
refused. Each share is claimed by its own conditional UPDATE
(`claimCoachShareForRelease` / `claimGymShareForRelease`, phase_ba columns
`coach_released_at` / `gym_released_at`), so it is paid exactly once however
many Sends race; the last share flips the payment to RELEASED. Send also takes
the payment's row lock first, so it decides on the row as a just-committed
refund left it. A refund after one share went takes that share back off its
party and the held one out of admin credit. Each party's "Waiting to be paid
out" shows its own share's status. Checked at Send time; a suspension
committed in the same instant as a Send is not serialised against it (both are
admin actions).

**A class place taken again is a new row** (bug fix 2026-09-19, phase_ba).
Re-registering used to reuse the cancelled `class_registrations` row, so the
second place recorded no payment (payments are unique per registration) and a
second cancel refunded out of the first payment — or handed back the first
cancel's kept half. Now a cancelled place is history with its own payment, QR
code and promo redemption; at most one place per client per class is not
CANCELLED (`ClassReRegistrationIT`). Session bookings already worked this way.

**A class without its coach pays nobody** (owner decision 2026-09-20,
phase_bl). While a class taken off a suspended coach waits for a new one
(`needs_new_coach`), its held payments are out of Send money and the parties'
waiting lists, and Send refuses them — scanned or not. Still coachless at
start − 2h, `ClassNoCoachCancellationScheduler` cancels the class (places
cancelled, waitlist closed, promo uses returned) and **moves no money**: the
payments stay HELD and appear in Admin → **Classes cancelled for no coach**
(`/api/admin/classes/no-coach-cancellations`), where admin refunds one place or
all through `refundPortionOfClassPayment` at 100% (out of escrow into My
Credit). Only a payment still wholly held is refundable there; one already sent
or confirmed as cash before the cancellation shows PAID_OUT and is a dispute's.
The job, a Send and a refund all take the payment's row lock, and Send reads the
class after it, so a Send racing the cancellation either finished first or is
refused; eight concurrent refunds pay once (`ClassCancelledForNoCoachIT`).

**Cash** is untouched: nothing of it is ever in admin credit, so the scan still
confirms and credits it directly.

## Known gaps — stated plainly

These are real and none of them are hidden behind reassuring language.

### 1. Authentication exists now — here is precisely what it does and does not cover

Added after this document was first written. Sign-in issues a 256-bit opaque
bearer token stored only as a SHA-256 in `auth_sessions`; requests authenticate
from an `Authorization` header; the security chain is deny-by-default. The QR
scanner's identity comes from that session, which closes what used to be the
single largest hole in this design.

**Covered:** every endpoint requires a session; `/api/admin/**` requires ADMIN;
`OwnershipGuard` refuses any request whose path names a user, client, coach or
gym that is not the caller's — returning 404 rather than 403, so ids cannot be
probed. Providers reach client data by *relationship* (a booking, package,
membership or class registration links them), not by role, so one compromised
coach account does not read every client. Sessions revoke instantly on logout,
suspension and password change.

**Also covered — records, not just owners.** A path naming a *record* says
nothing about whose it is, so the record is loaded and the people it concerns are
compared against the session. Done for bookings (client / coach / coach's gym),
class registrations (client / class coach / gym), packages (client / coach /
coach's gym), memberships (client / gym) and disputes (raiser / the provider it
is against). A record that does not exist is refused identically to one that is
not yours.

Each of those ids is spelled several ways across the codebase — a class
registration is `classRegistrationId`, `registrationId` *and* `classRegId` in
different controllers — so the guard matches every spelling. Keying on one would
have protected a third of the endpoints while looking finished, which is worse
than not guarding at all.

**Resolving a dispute is an admin action, not an ownership one**, and was being
enforced as neither: `PATCH /api/disputes/{id}/resolve` sits outside
`/api/admin/**`, so any signed-in user could have granted themselves a refund —
and an ownership check would not have helped, since the person raising a dispute
*is* a party to it. Now `hasRole("ADMIN")` by route rule, along with the
`/api/disputes/open` queue.

**Not covered:** a long tail of single-endpoint ids — a session note, a workout
template, a grocery list, a notification — roughly 25 path variables used by one
or two endpoints each. Same shape, much smaller blast radius. The guard is a
floor, not a ceiling.

**Also outstanding:** no token rotation on privilege change, and no
refresh-token split (a 30-day session token is long-lived by design).

### 2. Rate limiting is per-instance and in-memory.

Counters live in this JVM's heap. Two instances behind a load balancer each
allow the full quota; a restart forgets everything. Fix: move the buckets to
Redis or the database. The layers that do not depend on it — single use, expiry,
signatures, binding — are unaffected.

### 3. TLS is enforced in production only.

The `prod` profile sets `fitlink.security.require-https=true`, which makes
Spring Security refuse plain HTTP, and sends HSTS; with
`server.forward-headers-strategy=framework` it trusts the proxy's
`X-Forwarded-Proto`, so the proxy in front must be one that sets it. Local
development runs on plain HTTP, so a token on a shared network is readable in
transit there. The token is kept out of URLs so the *logs* are clean either way.
Note the scanner also needs a secure origin: browsers withhold the camera from
plain-HTTP pages other than `localhost`, so testing on a phone over the LAN
needs the ngrok tunnel (`frontend-tunnel`).

### 4. CSRF stays disabled, and that is now a reasoned position rather than an omission.

CSRF exists because browsers attach *cookies* automatically. This API
authenticates from an `Authorization` header, which they never attach
cross-site, and the security chain is `STATELESS` so no `JSESSIONID` is created
alongside it. There is nothing for a malicious page to ride. **If authentication
ever moves to cookies, CSRF protection must be re-enabled in the same commit.**

### 5. Fraud detection is heuristic and advisory.

Flags are raised for review; nothing is auto-blocked except by rate limit. A
determined attacker inside the rate limits and the TTL window will not be
stopped by it — they will be *recorded*, which is the honest claim.

### 6. Secrets management is a gitignored properties file.

`fitlink.qr.signing-key` and `fitlink.crypto.token-key` live in
`application-local.properties`, environment-overridable. That is appropriate for
this stage and is **not** a secrets manager. Production should use one, with
rotation. Rotating the QR signing key invalidates every outstanding credential
at once, which is the intended emergency lever.

### 7. Passwords are BCrypt, and sign-in is now rate-limited.

`LoginRateLimiter` caps failures on two independent buckets: **5 per account**
and **20 per address**, both over 15 minutes. Two buckets because there are two
attacks — hammering one victim, and one guess each against a thousand accounts,
which slips under any per-account limit. Only failures count, so a gym behind one
NAT address is invisible to it; a successful sign-in clears that account's
counter but deliberately *not* the address's, or an attacker holding one valid
login could reset their spray budget at will.

Applied to `/api/auth/login/password`, `/api/auth/google/link` (it verifies a
password, so leaving it open would just move the guessing there) and
`/api/auth/forgot-password` (each call mints a token and sends mail, so an open
endpoint is both a mail-bomb and a way to keep invalidating someone's reset link).

The refusal names no number and reads identically whether the account exists,
does not exist, or has simply been guessed at too often — otherwise the throttle
becomes the account-enumeration oracle that the login error text is carefully
written to avoid being.

**Same caveat as every limiter here: in-memory and per-instance.** Two backend
instances each allow the full quota, and a restart forgets everything.

---

## Operational notes

- **Fail closed, always.** Every path that cannot be sure refuses. Settlement and
  consumption share a transaction, so if the money cannot move the credential is
  not spent; a lost lock race is reported as already-used rather than retried.
- **Never logged:** tokens, signing keys, encryption keys. Exception messages in
  the crypto paths deliberately carry no detail, because they run on secrets.
- **Configurable expiry:** `fitlink.qr.ttl-seconds.settlement` (default 900) and
  `fitlink.qr.ttl-seconds.entry` (default 60).
