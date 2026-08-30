# FitLink — Security Architecture

How authentication, authorization and deployment fit together, and what a
production deployment must supply.

Companions: [AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md) (intent per role),
[SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md) (all 319 endpoints),
[SECURITY-QR.md](SECURITY-QR.md) (the QR threat model).

**Scope of this document.** It describes what exists. Several things a complete
security architecture would cover do not exist yet and are named as absent
rather than glossed: there is no error monitoring, no audit log, no correlation
id, no file storage, and no payment provider. See *Not built* at the end.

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

## 8. Not built

Named because a security document that omits its gaps is worse than none.

| Area | State |
|---|---|
| **Error monitoring** | No Sentry, no equivalent. No 5xx rate, no alerting. A production error is visible only in platform logs. |
| **Audit logging** | None. No structured record of logins, authorization failures, money movement, QR redemption or admin actions. |
| **Correlation ids** | None. A single request cannot be traced across layers. |
| **Money tests** | Almost none. Escrow, refunds, penalties and the credit ledger are the most intricate logic in the app and are essentially unverified. |
| **Concurrency tests** | None. Double-booking, double-redemption and concurrent refunds are untested. |
| **Idempotency** | No mechanism. Required before any real payment provider. |
| **Provider abstractions** | None — no `PaymentProvider`, `StorageProvider`, `EmailProvider`, `SmsProvider`. |
| **File upload / R2** | Does not exist. Certificates and ID documents are client-supplied URL strings; admin review approves a link, not a file. |
| **Rate limiting** | In-memory and per-instance. Redis needed once more than one instance runs. |
| **Notification delivery** | Database rows only. No email or SMS, so password reset cannot complete in production. |

The first three are Phase 7 of the security brief; the middle four are Phases 4
and 8; file upload is Phase 6.
