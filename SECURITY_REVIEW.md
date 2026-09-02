# FitLink — Security Review

Written 2026-09-02, at the close of the eight-phase security brief. The sixth
and last of its documents.

This is the honest summary: what the brief fixed, what it verified, what it
only *modelled*, and what is still open. A review that lists only the fixes is
marketing.

Companion documents:
[SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md) ·
[SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md) ·
[AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md) ·
[FILE_SECURITY.md](FILE_SECURITY.md) ·
[SECURITY-QR.md](SECURITY-QR.md) ·
[PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md)

---

## 1. Where it started

Every endpoint was `permitAll()`. Identity came from the request — a `userId`
in a path, a `scannerUserId` in a body — which is to say the application took
the caller's word for who they were. `/api/auth/forgot-password` returned the
reset token in its response, so naming an email address was enough to take the
account. The database password was in a committed file.

None of that is true now.

---

## 2. What each phase closed

| Phase | What it was | Where |
|---|---|---|
| 1 | Identity taken from the request; password reset vending tokens; booking and waitlist actions trusting a body-supplied party | §6b–§6f |
| 2 | No authorization at all → deny-by-default role rules over 319 endpoints, plus ownership | §6g |
| 3 | Secrets in git; no production profile; nothing failing closed at boot | §6h |
| 4 | Two real double-payment races in escrow release and refunds | §6i |
| 5 | QR credentials: forgery, tampering, replay, and one-scan settlement | §6j |
| 6 | Client-supplied media strings; SSRF surface; document validation | §6k |
| 7 | No correlation ids, no audit trail, no error monitoring | §6l |
| 8 | No provider seam; a payment webhook nothing could verify | §6r |

---

## 3. What is actually verified, and what is only modelled

This is the section that matters most, and the distinction was easy to lose.

**Verified against a real database** (integration suite, §6m–§6r — 26 tests):
escrow released once under concurrency; refunds conserving money; a QR
credential consumed once; slot capacity; duplicate purchases; idempotent
retries; and all four webhook properties. Every one was run against a
deliberately broken tree first, so a passing suite means something.

**Verified by unit tests over mocks** (315 tests): identity, ownership, role
rules, the production gate, token crypto, document and URL policy, the QR
verification state machine. These are sound about the code and say nothing
about the database beneath it — which is exactly the gap §6m was built to
close, and which it closed for the money and QR paths only.

**Not verified at all:**

- **The frontend against `RoleGuard`.** 91 screens; two were opened, and both
  turned up a wrong policy entry producing a 403 on a working feature (§6p).
  The remaining 89 are unexamined. This is the largest known risk in the
  authorization work and it is a *false-negative* risk — features refused, not
  data exposed.
- **`lockSingleton()`** on the platform balance. Exercised incidentally by the
  money tests; no test of its own.
- **Anything at all in production**, because nothing is deployed.

---

## 4. Known weaknesses, ranked

1. **Role policy is unproven on 89 of 91 screens** (§0.1). Mitigation exists
   and is not optional: run staging with `fitlink.security.role-guard=report`,
   collect real refusals, then switch to `enforce`.
2. **No file storage.** Certificates and ID documents are client-supplied URL
   strings; admin review approves a link, not a file. Malware scanning is
   impossible until R2 exists (FILE_SECURITY §4).
3. **No payment provider**, so no charge has ever been verified end to end.
   PAYMENT_INTEGRATION_READINESS §4 names the two decisions that must be made
   deliberately, particularly the compensating action a real gateway requires.
4. **Rate limiting is in-memory and per-instance.** Correct on one instance,
   worthless on two. Needs Redis before scaling out.
5. **The audit trail is log lines**, not rows. Durable once a deployment ships
   logs somewhere retained; there is no table and no tamper-evidence.
6. **Password reset cannot complete.** By design (§6d) and now one
   `EmailProvider` implementation away (§6r).
7. **Dev password hashes were destroyed** in an early migration and never
   restored; **rate limiters are duplicated** (§5). Both are live.
8. **`idempotency_keys` and `provider_events` are unbounded.** Neither is
   swept. Small today, not self-limiting.

---

## 5. What the brief got right, and one thing it did not

**Right:** ordering. Identity before authorization, authorization before money,
money before providers. Each phase rested on the one under it, and Phase 4's
concurrency fixes would have been unverifiable without Phase 1's identity work.

**Wrong, or at least under-stated:** the brief treated integration tests as a
phase-8-adjacent nicety. They were not. Building them first (§6m) found an
overbooking race in the first hour, then two more of the same shape in the
purchase paths (§6n), and then two broken endpoints simply by opening a screen
(§6p). **Five real defects, all of the same kind: a rule was written, and
nothing enforced it under load or in the wiring.** Unit tests over mocks cannot
find that class of bug, and this codebase had 309 of them at the time.

The lesson worth carrying: *the check is not the enforcement.* A guard clause
in a service is a statement of intent. What makes it true is a constraint, a
lock, or a test that runs against the real thing.

---

## 6. Sign-off, honestly

The eight phases are complete and the documents exist. **This is not a
penetration test and no external party has reviewed it.** It is the work of
reading the codebase against a brief, fixing what was found, and writing down
what was not fixed.

The application has never been deployed, never taken a payment, and never been
exposed to an untrusted network. Everything above describes the code, not
production experience with it — and the first deployment will find things this
review could not.
