# FitLink — remediation log (audit 2026-10-22)

All changes are **uncommitted** in two isolated worktrees; nothing was pushed
and the original checkouts were not touched.

| Repo | Worktree | Branch (from) |
|---|---|---|
| Backend | `/Users/deeebb/IdeaProjects/fitlink-secaudit` | `security-audit-2026-10-22` (from `backend` @ `54d71bd`) |
| Frontend | `/Users/deeebb/fitlink--frontend-secaudit` | `security-audit-2026-10-22-frontend` (from `frontend` @ `8bd3914`) |

No database migration was introduced. No API shape changed; the only new
answers are refusals (409 / 404 / 413 / 503) on requests that used to succeed
wrongly, and `/api/auth/google/session` + `/google/link` now answering
signed-out callers as the frontend always expected.

## Order and root cause per fix

| # | Finding | Root cause | Change | Files |
|---|---|---|---|---|
| 1 | SA-04 High | assignment trusted a body id and had no state check | pending-only, same gym, sellable, same entitlement | `pkg/service/ClientPackageServiceImpl.java` |
| 2 | SA-02 Medium | creation skipped the rule `assignCoach` already had | same affiliation + `requireSellable` | `schedule/service/ClassScheduleServiceImpl.java` |
| 3 | SA-03 Medium | any coach with a free slot accepted | same gym as the booking's coach | `booking/service/BookingServiceImpl.java` |
| 4 | SA-05 Low | position id not tied to the gym | 404 for a foreign position | `invitation/service/GymInvitationService.java` |
| 5 | SA-01 Medium | reset requests used the login failure buckets | separate reset buckets | `auth/service/LoginRateLimiter.java`, `user/reset/PasswordReset.java` |
| 6 | SA-14 Low | reset token stored raw | SHA-256 at rest | `user/reset/PasswordReset.java` |
| 7 | SA-15 Low | no BCrypt work for unknown email | decoy hash compare | `user/service/AuthServiceImpl.java` |
| 8 | SA-13 Low | admin creation unvalidated | password rule + email required | `user/service/AuthServiceImpl.java`, `RegistrationValidator.java` |
| 9 | SA-06 Medium | cap read only `Content-Length` | bounded body stream → 413 | `common/web/RequestSizeLimitFilter.java`, `common/exception/GlobalExceptionHandler.java` |
| 10 | SA-08 Medium | free-text URL rendered as href | `MapsLinkPolicy` on writes; `safeExternalUrl` on render | `common/validation/MapsLinkPolicy.java` (new), `gym/service/GymServiceImpl.java`; frontend `src/lib/safeUrl.ts` (new), `admin/Gyms.tsx`, `coach/GymDetail.tsx`, `client/GymDetail.tsx` |
| 11 | SA-09 Critical | card paths never call a gateway | `CardPaymentGate` (fail closed outside dev) | `payment/service/CardPaymentGate.java` (new), booking, class registration, package, membership services, `penalty/controller/PenaltyController.java` |
| 12 | SA-07 Low | two sign-in routes not public | added to `PUBLIC_ENDPOINTS` | `common/config/SecurityConfig.java` |
| 13 | SA-11 Medium | nothing stopped a dev-loading iOS archive | `ios:release`, `ios:check-release`, `scripts/check-ios-release.mjs` | frontend `package.json`, `scripts/check-ios-release.mjs` (new) |
| 14 | SA-10 High | outdated framework | Spring Boot 3.4.1 → 3.5.16 | `pom.xml` |
| 15 | frontend deps | patch-level advisories | `npm audit fix` (semver-compatible only): react-router 6.30.6, postcss 8.5.31, … | frontend `package-lock.json` |

## Tests added

| Test | Kind | Holds |
|---|---|---|
| `it/security/SecurityAudit20261022ProbeIT` (7) | real HTTP + Postgres | SA-01..07, each with a legitimate-request control |
| `common/validation/MapsLinkPolicyTest` (16) | unit | SA-08 accept/refuse matrix |
| `common/web/RequestSizeLimitFilterTest` (3) | unit | SA-06 chunked over/under, declared over |
| `auth/service/ResetRequestThrottleTest` (2) | unit | SA-01 both directions |
| `payment/service/CardPaymentGateTest` (3) | unit | SA-09 prod / dev / configured |
| `user/reset/PasswordResetExposureTest#storesOnlyAHash` | unit | SA-14 |
| frontend `tests/security/safeUrl.test.ts` (2) | unit | SA-08 render half |

Every probe was run against the unpatched tree first and failed (7/7); see
`baseline/probe-run-before-fix.log`.

## Compatibility notes

- **Card sales in production** are refused until a real gateway exists. This is a deliberate behaviour change for prod only (dev keeps `allow-simulated=true`). If the owner instead wants to launch with Tokens only, nothing more is needed; with Paymob, wire each path to charge first.
- **Gym "assign coach"** now requires the replacement package to match the bought one (type, delivery, sessions, duration). If the business wants assignment across package sizes, relax that clause deliberately — the gym and pending checks must stay.
- **Gym map links** that are not https Google Maps URLs are refused on save; existing bad rows simply stop rendering as links.
- **Reset links** issued before deployment stop working (≤ 1 h lifetime).

## Manual actions not performed (need the owner)

1. Paymob: integrate and charge before recording (SA-09 / B2).
2. Rotate the local dev Postgres password (SA-12).
3. Run `npm run ios:release` before every App Store archive, or add `node scripts/check-ios-release.mjs` as an Xcode Release build phase (SA-11).
4. Deployment: proxy body-size limit, `server.tomcat.remoteip.internal-proxies` for the real proxy, Redis-backed rate limits before >1 instance (SA-06, SA-17).
5. Decide whether coach acceptance should gate a class (SA-02 note).
6. Frontend major upgrades (vite 8, tailwind 4, Capacitor CLI 8.4.3+ / React Router 7) — build-time advisories only.
