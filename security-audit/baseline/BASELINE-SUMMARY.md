# FitLink security audit — baseline (before any remediation)

Frozen record of what was found before any code changed. Do not edit; the
post-fix state lives in `../verification-report.md`.

| | |
|---|---|
| Date | 2026-10-22 / 23 |
| Backend | `abdelrahman-eldeeb/fitlink` branch `backend` @ `54d71bd`, audited in worktree `fitlink-secaudit` on branch `security-audit-2026-10-22` |
| Frontend | `/Users/deeebb/fitlink--frontend` branch `frontend` @ `8bd3914` (read-only at baseline) |
| Baseline tests | 539 unit (1 skipped) + 682 integration (2 skipped), 0 failures — `./mvnw -Pit verify`, JDK 21, Postgres 5434 `fitlink_it` |
| Strix | 1.7.0 installed (`uv tool install strix-agent`), 9 skills installed — **no scan run**: no Docker, no LLM key (see report §2) |

## Tools run at baseline

| Tool | Version | Scope | Result file | Outcome |
|---|---|---|---|---|
| gitleaks | 8.30.1 | full git history (both branches share one repo), frontend `src ios dist dist-remote public native` | `gitleaks-*.json` | 5 history hits + 4 tree hits, all false positives (committed test-only keys, a UI label, test fixtures). Separate check: the **current local dev DB password equals the one committed in 8c86876f (2026-06-23)** |
| osv-scanner | 2.7.0 | `pom.xml` (transitive), frontend `package-lock.json` | `osv-*.json` | Backend: Spring Boot 3.4.1 line — tomcat-embed-core 10.1.34 (30 advisories, several CVSS 9.x), spring-webmvc, spring-security 6.4.2, jackson 2.18.2, postgresql 42.7.4, logback 1.5.12. Frontend: build tooling (vite, postcss, tailwind chain), react-router 6.30.4 |
| npm audit | npm 11.12.1 | frontend | `npm-audit-frontend.json` | 10 high, 10 moderate — all build-time except react-router-dom (moderate, not reachable: no user-controlled navigation targets) |
| semgrep | 1.182.1, `--metrics=off` | backend `src/main` (p/java, p/owasp-top-ten, p/secrets); frontend `src` (p/react, p/typescript, p/javascript, p/secrets, p/owasp-top-ten) | `semgrep-*.sarif` | 0 findings both |
| Endpoint extractor (audit-written) | — | all `@RestController`s | `endpoints.json` | 427 mappings; 38 with path variables `OwnershipGuard` does not recognise (15 outside `/api/admin`, each traced by hand — all safe); 44 taking ids from body/query (each traced) |
| Runtime probes | `SecurityAudit20261022ProbeIT` | real HTTP against an embedded server + throwaway `fitlink_it` DB | `probe-run-before-fix.log` | **7 of 7 failed = reproduced** |

## Findings at baseline

Severity is realistic exploitability × impact, not the worst conceivable case.

| ID | Sev | Title | Evidence |
|---|---|---|---|
| SA-09 | Critical (known: B2 / FL-02, still open) | Card sales of sessions, classes, packages, memberships are simulated; production boots on the mock provider with no guard | code; PRODUCTION_READINESS_REPORT B2 |
| SA-04 | High | A gym re-assigns any client package it can see to **any coach package in the system**, assigned or not → that coach reads/writes the client's health records | probe: assign → 200, foreign coach reads health notes → 200 |
| SA-10 | High | Framework stack 3.4.1 (Dec 2024) with many published advisories, OSS support for 3.4 ended | osv-scanner |
| SA-02 | Medium | A gym creates a class naming **any** coach (not employed, unapproved, suspended); "coach must accept" is never enforced → class sold under that name and the coach reads registrants' records | probe: 201, registrant profile → 200 |
| SA-03 | Medium | A gym moves a pending booking onto **any** coach with an open slot | probe: 200 |
| SA-01 | Medium | `forgot-password` spends the **login** per-account failure budget: 5 anonymous requests lock anyone out of signing in for 15 min | probe: correct password → 429 |
| SA-06 | Medium | Body-size cap reads only `Content-Length`; a chunked body skips it on anonymous endpoints (memory DoS) | probe: 11 MB chunked accepted, parsed, 409 |
| SA-08 | Medium | `googleMapsUrl` (anonymous gym sign-up / gym profile) stored unvalidated and rendered as `<a href>` for admins, coaches, clients; a `javascript:` value runs same-origin with the bearer token in reach (verified same-tab); only the incidental `target=_blank` blocked it in the Chromium tested | code + browser probe |
| SA-11 | Medium | iOS native project currently synced with `server.url` = dev tunnel; an archive now would ship an app that loads all its code from a dev host | `ios/App/App/capacitor.config.json` |
| SA-05 | Low | Invitation accepts another gym's `positionId` | probe: 200 |
| SA-13 | Low | `POST /api/auth/admin/admins` applies no password or email policy | code |
| SA-14 | Low | Password-reset tokens stored in plaintext (DB read ⇒ takeover within 1 h) | code |
| SA-15 | Low | Login answers faster for an unknown email (no BCrypt run) — timing enumeration | code |
| SA-12 | Low | Local dev DB password still equals the one in git history (private repo, local DB) | hash comparison |
| SA-07 | Low (functional) | `/api/auth/google/session` and `/google/link` are called by the signed-out frontend but are not public → Google sign-in cannot finish | probe: 401 / 401 |
| SA-16 | Info | Bearer token in `localStorage` (WebView sandbox on iOS; XSS would reach it) | code |
| SA-17 | Info | Per-account lockout is inherent to the limiter design (5 wrong passwords lock the owner too); per-IP buckets depend on proxy config (`server.tomcat.remoteip`) | code |

## False positives at baseline (with reason)

- gitleaks `application-it.properties` keys — deliberately committed, test-only, documented in the file.
- gitleaks `Finance.tsx` / bundles `TOKEN_PURCHASE` — a ledger-type label, not a key.
- gitleaks `TestImages.java`, `AuditLogTest.java` — test fixtures.
- Unrecognised path variables: `purchaseId` (`requireOwn` checks client), `publicId` (owner compared), `visitId` (`ownVisit`), `planDate`/`listDate` (dates under a pinned client), `provider` (enum, user pinned), mock `activityId`/`workoutId` (scoped to caller, prod refuses mock), `slot` (hero slides, admin-only by RolePolicy).
- Concatenated `@Query` strings — compile-time constants. `InlineFileMigrator` SQL — constant table list.
