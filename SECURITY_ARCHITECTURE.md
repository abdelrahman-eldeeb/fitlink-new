# FitLink — Security Architecture

How authentication, authorization and deployment fit together, and what a
production deployment must supply.

Companions: [AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md) (intent per role),
[SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md) (all 319 endpoints),
[SECURITY-QR.md](SECURITY-QR.md) (the QR threat model).

**Scope of this document.** It describes what exists. Several things a complete
security architecture would cover do not exist yet and are named as absent
rather than glossed: there is no file storage, no payment provider, and no
integration test touching a real database. See *Not built* at the end.

---

## 1. Authentication

Bearer token, backed by a row in `auth_sessions`. Not a JWT: the session is
state the server owns, so revocation is immediate rather than a matter of
waiting out an expiry.

| Property | How |
|---|---|
| Token generation | `SecureRandom`, stored hashed |
| Transport | `Authorization: Bearer <token>` header |
| Storage (browser) | `localStorage`, key `fitlink_session_token` |
| Expiry | 30 days |
| Revocation | Immediate — suspension, password change, sign-out, sign-out-all |
| Re-validation | `authenticate()` re-reads status and role on **every** request |

That last row is what makes the 30-day lifetime defensible. A suspended account
stops working on its next request, not when its token expires. It is also why
there is no refresh-token split: a refresh cycle buys little that live
revocation does not already provide. Revisit if sessions ever become stateless.

**CSRF is disabled, and that is correct here.** The token travels in a header
the application sets explicitly, never in a cookie, so a browser will not attach
it to a cross-site request — there is nothing to forge. `SessionCreationPolicy`
is `STATELESS`, so no `JSESSIONID` exists alongside it either. **If
authentication ever moves to cookies, CSRF protection must be reconsidered in
the same commit**, along with `HttpOnly`, `Secure` and `SameSite`.

**Login throttling:** 5 attempts per account, 20 per IP. In-memory and
per-instance — two instances each allow the full quota and a restart forgets
everything. Redis is the fix, and this is a real limitation once more than one
instance runs.

## 2. Authorization — three layers

A request passes all three or it is refused.

```
  route rules (SecurityConfig)   public? authenticated? admin-only?
            ↓
  RoleGuard  → RolePolicy        may an account of this KIND call this?   → 403
            ↓
  OwnershipGuard                 is this particular record YOURS?         → 404
            ↓
  service-layer business rules   is the operation legal right now?
```

**Why the status codes differ.** `OwnershipGuard` answers 404 deliberately:
"that exists but is not yours" confirms an id is real, which is what someone
walking through numbers wants. That reasoning does not extend to role — a role
refusal is identical for every id, so it leaks nothing, and 403 is both honest
and far easier to debug.

**Default-deny at both ends.** `anyRequest().authenticated()` is the last route
rule, and `RolePolicy` refuses an endpoint no rule matches. A new endpoint
written without an authorization decision fails in development rather than
shipping open. `RolePolicyCoverageTest` enumerates the real controller surface
by reflection and fails the build if any endpoint loses its rule.

**Identity is never taken from the request.** `SessionOwnership` treats a
supplied `userId`, `clientProfileId` or `coachProfileId` as a claim to verify
against the session, never as an instruction. Admins excepted.

## 3. Transport and headers

| Header | Value | Set by |
|---|---|---|
| `Strict-Transport-Security` | `max-age=31536000; includeSubDomains` | Spring Security |
| `X-Frame-Options` | `DENY` | Spring Security |
| `X-Content-Type-Options` | `nosniff` | Spring default |
| `Referrer-Policy` | `no-referrer` | Spring Security |
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'` | `SecurityConfig` |
| `Permissions-Policy` | all features `()` | `SecurityConfig` |

The CSP is not defending this application's own pages — it serves JSON, and the
frontend lives on Cloudflare Pages with its own policy. It defends against
anything a browser could be talked into rendering from this origin: an error
page, a redirect landing, anything reflected. `default-src 'none'` is exactly
true of an API and costs it nothing.

HSTS is only emitted over HTTPS, so it is correctly absent from local plain-HTTP
responses.

## 4. CORS

Two independent inputs:

- `fitlink.security.cors.allowed-origins` — exact origins, comma-separated.
  **A deployment must set this.** Cloudflare Pages serves from a fixed https
  origin matching none of the development patterns.
- `fitlink.security.cors.allow-dev-origins` — the localhost / private-range /
  ngrok patterns. On in development, off in production.

`allowCredentials` is off and nothing trusts an `Origin` header, so CORS here is
defence in depth rather than the boundary. The boundary is the bearer token.

Note the failure mode this is shaped around: a same-origin `GET` sends no
`Origin` header and sails through, while a same-origin `PATCH`/`POST` always
sends one. A missing origin therefore produces working reads and failing
writes — which reads as a broken feature, not a CORS problem.

## 5. Deployment

### Railway (backend)

Activate the profile: `SPRING_PROFILES_ACTIVE=prod`. Without it none of
[`application-prod.properties`](src/main/resources/application-prod.properties)
applies and `ProductionSafetyCheck` never runs.

Required environment variables:

| Variable | Notes |
|---|---|
| `DATABASE_URL` | Neon connection string, TLS required |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | Least-privileged role, not the Neon owner |
| `FITLINK_QR_SIGNING_KEY` | `openssl rand -base64 32`. **Per environment.** Rotating invalidates every outstanding QR at once — the intended emergency lever. |
| `FITLINK_SECURITY_CORS_ALLOWED_ORIGINS` | The Pages origin, https |
| `FITLINK_FRONTEND_BASE_URL` / `FITLINK_BACKEND_BASE_URL` | Public URLs |

**The pairing that must not be half-done.** `fitlink.security.require-https`
and `server.forward-headers-strategy=framework` belong together. Railway
terminates TLS at its edge and forwards plain HTTP with the real scheme in
`X-Forwarded-Proto`. With `require-https` on and forwarded headers unset, Spring
sees http, decides every request is insecure, and redirects it to a URL it also
builds as http — a redirect loop on every endpoint, which looks like a broken
deploy rather than a security setting. `ProductionSafetyCheck` refuses to start
if only one is set.

Verified locally under the prod profile:

| Request | Result |
|---|---|
| Plain HTTP, no forwarded header | **302** — redirected, not served |
| `X-Forwarded-Proto: https` | **401** — accepted as secure, reaches the auth layer |

**Trusted proxy boundary.** `forward-headers-strategy=framework` makes the
application trust `X-Forwarded-*` from whatever connects to it. That is safe
only because Railway's edge is the sole ingress. If the app ever becomes
directly reachable, a client can forge `X-Forwarded-Proto: https` and defeat the
HTTPS requirement — and `X-Forwarded-For`, which the login rate limiter keys on,
becomes spoofable, letting one attacker bypass the per-IP quota.

### Neon (database)

- TLS in the connection string.
- **A least-privileged role**, not the Neon owner. It needs DML on the
  application tables; it does not need `CREATE`/`DROP`, and `ddl-auto=validate`
  means Hibernate never asks for them.
- Schema is hand-run SQL. A fresh database gets
  `db/baseline_2026_08_30.sql` and nothing else — see HANDOFF §2.
- Invariants belong in the database where they can: the unique index on
  `lower(email)`, the unique booking-slot constraint, the provider CHECKs.
- Pool sized by `DB_POOL_MAX` / `DB_POOL_MIN`; Neon's connection ceiling is
  lower than a default Hikari pool assumes.
- **Backups are Neon's point-in-time restore and nothing else.** No application
  export exists, and restore has never been rehearsed. Rehearsing it is
  outstanding work, not a solved problem.

### Cloudflare Pages (frontend)

Serves the built SPA. It holds no secret — the backend base URL is public
configuration, and the session token is per-user and lives in that browser's
`localStorage`. Its origin must appear in the backend's allowed origins.

## 6. Secrets

| Where | What |
|---|---|
| `application-local.properties` | Development only. Gitignored, never committed — verified against the full history. |
| Platform environment variables | Production. Outrank both properties files. |
| `application-prod.properties` | **Policy only, no secret values.** Every secret is an `${ENV_VAR:}` reference. |

`ConfigPresenceCheck` fails fast outside production when a required local value
is missing, so a fresh clone gets a clear message rather than a confusing
runtime error.

> **A production blocker found while writing this, now fixed.**
> `spring.config.import` pointed at `application-local.properties` *without*
> `optional:`. That file is gitignored, so it does not exist in a built image,
> and a mandatory import of a missing resource stops the context before anything
> else runs. A deployed instance could never have started, whatever environment
> variables were set — and the failure would have looked like a build problem.
> The import is optional now and the fail-fast behaviour moved into
> `ConfigPresenceCheck`, scoped to non-production.

## 7. The production gate

`ProductionSafetyCheck` runs as an `EnvironmentPostProcessor` — before any bean
exists — and refuses to start the `prod` profile if any development bypass is
on. It reports every problem at once rather than one deploy at a time.

It checks: reset-token exposure, `role-guard` report mode, `require-https`,
forwarded headers, dev CORS origins, empty/wildcard/non-https origins,
`ddl-auto`, stack-trace exposure, and QR signing key presence and length.

It began as an ordinary `@PostConstruct` bean, and a deployment rehearsal showed
why that was wrong: bean creation order decided who failed first, and a missing
QR key blew up inside `QrTokenService` several beans earlier, replacing the
checklist with a nested `UnsatisfiedDependencyException`. The instance still
refused to start — but the message is most of the value.

**What it does not prove.** It cannot tell whether the `prod` profile is
actually active on the deployed instance, whether the platform's own settings
agree with it, or whether a secret is strong rather than merely long. "Boots in
production" means "no known bypass is on", not "the deployment is secure".

## 8. Observability

### Correlation ids

`CorrelationIdFilter` gives every request an id, puts it in SLF4J's MDC, and
echoes it back as `X-Request-Id`. The log pattern renders it on every line, the
audit trail records it, and Sentry tags every event with it — so an entry in
one lines up with the others without guessing from timestamps. A user quoting
the header from a failed request leads straight to their own log lines.

**A caller may supply the header**, so a trace can start at the frontend, and it
is therefore untrusted input heading for a log file. It is accepted only if it
looks like an id — bounded length, conservative alphabet — because a newline in
it lets a caller write their own log lines, including plausible-looking audit
entries. Anything failing the check is replaced rather than rejected: the header
is a convenience, and refusing the request over it would turn a cosmetic problem
into an outage.

It is cleared in a `finally` block. Tomcat reuses threads, and an id left behind
is inherited by the next request on that thread — which is worse than no id,
because the logs are then confidently wrong.

### The audit trail

`AuditLog` writes structured `key=value` entries to a dedicated `fitlink.audit`
logger, so a deployment can route them somewhere durable without shipping every
line of framework chatter with them.

| Event | Where |
|---|---|
| `auth.login.succeeded` / `auth.login.failed` | `AuthController.rateLimited` — the single choke point both sign-in paths pass through |
| `authorization.denied` | `RoleGuard` |
| `payment.escrow.released` | `PaymentServiceImpl.releaseHeldPayment` |
| `payment.refunded` | `PaymentServiceImpl.reverseSplit`, shared by all three refund paths |
| QR scan outcomes | Already durable — `QrAuditService` writes `qr_scan_events` rows, which is better than a log line and predates this work |

**Sentry is not this.** Sentry records what went wrong; most of what matters
here went right — a refund was issued, an account was suspended — and would
never reach an error monitor.

**What is never written.** `AuditLog` redacts by key (anything matching
password/token/secret/otp/credential/…) *and* by value shape: a run of 40+
token-alphabet characters is replaced, and a `data:` URL becomes `[document]`.
That second rule matters because a QR token, a session token and a reset token
are all high-entropy strings, so passing one under an innocent key is easy and
invisible. Values are escaped so one entry stays one entry.

One deliberate exception: **a failed login records the email address.** It is
PII, and detecting credential stuffing against a particular account needs it.
Successful logins record the user id instead.

### Sentry

Off unless `sentry.dsn` is set, which is correct everywhere except a deployed
environment — an error monitor that silently ships payloads from a developer's
laptop is a data-protection problem, not a convenience.

`SentryConfig` sets `sendDefaultPii=false` and scrubs explicitly in
`beforeSend`: the `Authorization` header (a **live bearer token**, a working
credential for the account that just hit an error), cookies, the entire request
body, and query parameters that look sensitive. Belt and braces on purpose —
this is the one integration where a mistake is irreversible, because the data
is already somewhere else by the time anyone notices.

**4xx is not an error.** The 0.3% target in the brief is a *server*-error
target. Expected 400/401/403 responses are the system working, and counting
them would bury the 5xx signal under how many people mistype a password. The
application maps those to status codes rather than letting them propagate, so
they never reach Sentry's uncaught handler; what does reach it is an unhandled
exception, which is by definition a 500.

**Still to do in the Sentry UI**, which is configuration rather than code: an
alert on the 5xx rate crossing 0.3%, an alert on database-connection failures,
and a release marker per deploy so a regression can be attributed.

## 9. Not built

Named because a security document that omits its gaps is worse than none.

| Area | State |
|---|---|
| ~~**Integration tests**~~ | **Built** (HANDOFF §6m–§6r). 26 tests against a real Postgres cover the primitives this table used to say nothing covered: the booking-slot constraint, `claimForRelease`, the refund row locks, `QrCredential.@Version`, plus slot capacity, duplicate purchases, idempotency and the payment webhook. `lockSingleton()` is still exercised only incidentally. |
| ~~**Idempotency**~~ | **Built** (§6q). `Idempotency-Key` on the five purchase endpoints; the frontend sends one per attempt. Webhook events dedupe on `provider_events`. |
| ~~**Provider abstractions**~~ | **Built** (§6r). `PaymentProvider`, `StorageProvider`, `EmailProvider`, `SmsProvider`, each with a default that reports itself unconfigured. No vendor is integrated — that was never the ask. |
| **Audit durability** | The audit trail is log lines. Durable enough once a deployment ships them somewhere retained, but there is no database table and no tamper-evidence. |
| **File upload / R2** | Does not exist. Certificates and ID documents are client-supplied URL strings; admin review approves a link, not a file. `StorageProvider` is the seam it will plug into. |
| **Rate limiting** | In-memory and per-instance. Redis needed once more than one instance runs. |
| **Notification delivery** | Database rows only. No email or SMS provider is configured, so password reset still cannot complete — but it is now one `EmailProvider` implementation away rather than a change to the reset flow. |
| **Role policy in practice** | 89 of 91 screens have never been driven against `RoleGuard`. The two that were each turned up a wrong entry (§6p). See SECURITY_REVIEW §4. |

Audit durability is the Phase 7 remainder; file upload is Phase 6 and needs R2.
The last row is verification debt rather than missing code, and it is the
largest one left — see [SECURITY_REVIEW.md](SECURITY_REVIEW.md).
