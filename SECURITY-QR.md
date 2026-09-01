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

## Verification order, and why it is that order

1. **Rate limit** — refused before any work happens, so a rejected attempt costs
   nothing.
2. **Signature** — arithmetic only. A forged or edited token never reaches the
   database. This is a denial-of-service guard and removes a timing signal.
3. **Existence** — lookup by hash.
4. **Revoked → used → expired** — state, cheapest and least revealing first.
5. **Scanner authorisation** — last, because it is the most informative.
6. **Consume and settle**, in one transaction.
7. **Audit**, in a separate transaction so it survives the rollback it describes.

Everything that fails returns one of four messages: `QR CODE EXPIRED`,
`QR CODE ALREADY USED`, `INVALID QR CODE`, `QR CODE NOT AUTHORIZED`. Revoked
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
| 9 | **Man-in-the-middle** | HTTPS/TLS in deployment; the token travels in a POST body, never a path or query string, so it stays out of access logs, browser history, proxy caches and `Referer` headers. Image responses are `no-store` | **Dev runs on plain HTTP** — see Known gaps |
| 10 | **Database compromise** | Tokens stored only as SHA-256 hashes; the renderable copy is AES-GCM encrypted with a key held outside the database. A dump yields neither working credentials nor the ability to forge new ones (the HMAC key is also external) | An attacker with the database *and* both keys |
| 11 | **API abuse / automated scanning** | Three independent sliding-window rate limits — per token (10 / 5 min), per scanner (60 / min), per address (100 / min). Over-quota attempts still count, so hammering keeps the window full | Per-instance only — see Known gaps |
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
| 24 | **Authorization bypass** | Deny-by-default (`anyRequest().authenticated()`); `/api/admin/**` and `/api/auth/admin/**` require ADMIN; `OwnershipGuard` pins every `{userId}`/`{clientProfileId}`/`{coachProfileId}`/`{gymId}` in a path to the session; since 2026-08-30 `RoleGuard` also refuses `POST /api/qr/verify` to a CLIENT outright, so a client cannot reach the scan endpoint at all | Ownership not expressed in a path (e.g. a bare booking id) still needs service-level checks |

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

### 3. TLS is not enforced by the application.

Local development runs on plain HTTP, so a token on a shared network is
readable in transit. Deployment must terminate TLS and redirect HTTP, and should
add HSTS. The token is kept out of URLs specifically so that the *logs* are
clean even when the transport is not.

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
