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

**Verified against a real database** (integration suite, §6m–§6t — 32 tests):
escrow released once under concurrency; refunds conserving money; a QR
credential consumed once; slot capacity; duplicate purchases; idempotent
retries; all four webhook properties; and the ownership relationships resolving
to the people they name rather than to nobody. Every one was run against a
deliberately broken tree first, so a passing suite means something.

**Verified by unit tests over mocks** (340 tests): identity, ownership, role
rules, the production gate, token crypto, document and URL policy, the QR
verification state machine. These are sound about the code and say nothing
about the database beneath it — which is exactly the gap §6m was built to
close, and which it closed for the money and QR paths only.

**Verified against the frontend's own source** (§6s): all 85 routed screens,
392 distinct `(role, method, path)` calls, resolved through the real
`RolePolicy`. See "the frontend call surface" below for what that does and does
not settle. It replaced the 89-screen manual pass and found five more wrong
policy entries — two and a half times what opening two screens by hand found.

**Not verified at all:**

- **Ownership, for any of those 392 calls.** `FrontendCallSurfaceTest` answers
  "may this *kind* of account call this?" and stops there. Whether the caller
  then gets the record is `OwnershipGuard`'s question, it needs a database and
  a relationship, and nothing drives it from the frontend's side. Nine calls
  are known to fail it — see the quarantine below.
- **That any screen renders.** The extractor reads source, not a browser. A
  screen whose calls are all permitted can still be broken in every other way.
- **`lockSingleton()`** on the platform balance. Exercised incidentally by the
  money tests; no test of its own.
- **Anything at all in production**, because nothing is deployed.

### The frontend call surface

The two 403s in §6p were found by opening two screens. The obvious plan was to
open the other 89, and the obvious plan was wrong: it is a day of clicking that
proves nothing the next commit cannot undo, and it depends on reaching every
branch of every screen with the right data in front of it.

The same question answers statically. The router says which role's
`ProtectedRoute` reaches each screen; the screen's import closure says which
`src/api/` functions it can call; those functions say which method and path.
`tools/extract-call-surface.mjs` in the frontend repo walks that and writes
`frontend-call-surface.json`; `FrontendCallSurfaceTest` resolves every row
through the real `RolePolicy` and fails on any call `RoleGuard` would refuse.
Regenerate with `npm run call-surface` after touching a screen, a route, or an
api module.

**What it settles.** Every call every screen can make, for the role that
reaches it, every build, in about a second — including calls behind a tab, a
modal or an error branch that a manual pass would have to think to reach.

**What it does not.** Three things, and each is a real limit:

1. *Role, not ownership* — see above.
2. *Reachability over-approximates.* A shared component's client-only call is
   attributed to every role that renders it. That is the safe direction, and
   the eleven genuinely role-conditional calls are listed in the extractor's
   `CONDITIONAL` table with the reason each was checked off by hand.
3. *It reads `src/api/`.* A path built anywhere else is invisible — so the
   extractor reports unresolvable calls on stderr rather than dropping them,
   and there are currently none.

**The quarantine is empty.** It held nine calls made with a role and refused
for a reason that was *not* a wrong role rule; all nine are closed in §6t, and
the test now asserts the list is empty rather than merely not growing. Worth
keeping in mind what they turned out to be, because the count is misleading:
they were three bugs, not nine, and only one lived in the authorisation code.
Six were a single missing relationship — a coach's employing gym, which
`ownsCoachProfile` could not see while `bookingVisibleTo` and an entire
gym-creates-a-package endpoint assumed it could. Two were an inquiry whose
guards pointed the opposite way to its own entity, leaving the endpoint
reachable by nobody. One was a button that raised a dispute against the coach
who pressed it.

Two things in that are worth carrying. First, **an endpoint reachable by nobody
is the characteristic failure of two independent guards**: each refuses a
different role, coverage tests see a rule on every endpoint, and nothing adds
the two refusals together. Two of the wrong entries found across §6s and §6t
were of that kind — the POSTs on `/api/health-metrics/*/annotations` and
`/api/coaches/*/inquiries`. A third, `PATCH /api/inquiries/*/respond`, was the
cousin worth knowing too: reachable, but only by the wrong party, because both
layers agreed and both were wrong the same way. Second, the six needed **both** layers widened — a fix to
one alone turns a 403 into a 404 and looks, from the screen, exactly the same.

---

## 4. Known weaknesses, ranked

1. **Ownership has no equivalent of the call-surface test.** Its rules are now
   individually pinned against Postgres (§6t), and the nine calls that failed
   them are fixed — but they were found by reading each one by hand, and
   nothing in the build would find the next. The role half is checked every
   build; this half is checked one rule at a time, by whoever remembers to.
   That asymmetry is the largest remaining risk in the authorization work, and
   it is still a *false-negative* risk: features refused, not data exposed.
   The `fitlink.security.role-guard=report` staging pass remains worth running
   for the same reason — real requests exercise ownership too.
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
