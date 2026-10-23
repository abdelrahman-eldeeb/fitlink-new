# FitLink — remaining risks and untested areas (after the 2026-10-22 audit)

A clean result here is not proof of security. This lists what is still open,
what was never tested, and why.

## Open risks, ranked

| # | Risk | Why still open | Next step |
|---|---|---|---|
| 1 | **No real payment gateway (B2).** Card sales are now refused outside dev, so production can sell only with Tokens granted by admin — or nothing. | Needs a Paymob merchant account, sandbox keys, and the owner's escrow/legal decision (PAYMENT_INTEGRATION_READINESS §4). | Integrate: charge → provider reference → webhook confirms → only then HELD. Reuse the Token purchase pattern (verify + webhook + de-dup). |
| 2 | **Spring Framework 6.2 advisories fixed only in 7.x** — GHSA-j9f9-w8pj-32f8 (SSE stream corruption; FitLink uses SSE at `/api/events/stream`) and GHSA-pc63-qcmh-9cmg (XsltView — not used). | Fix exists only on Spring Framework 7 / Spring Boot 4: a major migration. | Assess the SSE advisory's preconditions against `LiveEventHub`; plan the Boot 4 upgrade before or soon after launch. |
| 3 | **Ownership has no systematic test** (SECURITY_REVIEW §4.1). This audit found four new holes of exactly that kind (SA-02..05), all in services reached through body ids. | Structural: `OwnershipGuard` reads path variables only. | Keep the rule "every body id goes through `SessionOwnership` or a same-tenant check", and add a probe per new write endpoint. |
| 4 | **Coach acceptance of a class is decorative** (`coachAssignmentStatus` written, never read). | Product decision. | Decide whether PENDING blocks sale and roster access. |
| 5 | **Account lockout by wrong passwords** — five failures lock the owner for 15 min (SA-17). | Inherent trade-off of the per-account limit. | Progressive delay / CAPTCHA / notify-and-allow-with-reset. |
| 6 | **Rate limits are in memory and per instance; proxy address handling.** | Needs Redis and the real proxy's addresses. | Configure `server.tomcat.remoteip.internal-proxies`; shared limiter store before scaling out; body-size limit at the proxy. |
| 7 | **Password reset email, legal/consent, account deletion (B7, B8), deployment (B9)** | Owner actions. | As in PRODUCTION_READINESS_REPORT. |
| 8 | **Frontend build-tool advisories** (vite 5, tailwind 3 chain, esbuild, Capacitor CLI's uuid/xcode) and react-router 6 advisories. | Fixes are major upgrades. Not exploitable in the shipped app (dev server / build only; no user-controlled navigation target). | Upgrade during a planned tooling pass; never expose the Vite dev server beyond localhost. |
| 9 | **iOS release hygiene** relies on running `npm run ios:release`. | No Xcode build phase was added (project file left untouched). | Add `node scripts/check-ios-release.mjs` as a Release-only Run Script phase. |
| 10 | **Local dev DB password = the one in git history** (SA-12). | Requires changing your local Postgres. | `ALTER USER postgres PASSWORD '…'` + update `application-local.properties`. |
| 11 | Bearer token in `localStorage` (SA-16). | Design choice; no XSS sink found. | iOS: Keychain-backed storage; web: keep CSP strict on the frontend host. |

## Not tested, and why

| Area | Reason |
|---|---|
| **Strix scans (any mode)** | No Docker on this Mac and no LLM API key; the managed cloud would upload source and spend credits, which were not authorised. Strix 1.7.0 and its 9 skills are installed and ready — see the report §2 for the exact commands. |
| Production / staging infrastructure, TLS, headers at the edge, bucket policies on the real R2 account, CI/CD | Nothing is deployed; there is no CI workflow in either repo. |
| Paymob, email, SMS, Google Calendar, Firebase | Not implemented (mocks/seams only). |
| WHOOP live API, Strava live API | Real providers exist but were not called (no credentials; WHOOP not activated). Covered by code review and the mock/IT paths only. |
| Android app | Not present in the repository. |
| iOS binary (ATS, entitlements, Keychain, jailbreak behaviour) | No archive was built or inspected; only the Capacitor config and Info.plist source were reviewed. |
| Denial-of-service beyond one 11 MB request | Out of scope by instruction (no DoS testing). |
| Browser matrix for SA-08 | Tested in one Chromium engine; the fix makes the browser question moot. |
| AI features | The AI companion is frontend-only with no model or tools connected — no surface to test. |
| Every one of ~412 endpoints at runtime | Runtime probes targeted the suspected flaws; the existing 689-test integration suite exercises the rest. Role coverage is checked statically by `FrontendCallSurfaceTest`. |
