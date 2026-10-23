# Instructions for Strix runs against FitLink

Authorised scope: this repository (white-box) and, if given, a backend started
locally from it with the throwaway database. Never production, never real
payment providers, no denial-of-service, no bulk data extraction.

Stack: Spring Boot 3.5 (Java 21) REST API under `/api`, bearer-token sessions
(`Authorization: Bearer`), roles CLIENT / COACH / GYM_MANAGER / ADMIN.
Authorization layers: `SecurityConfig` route rules → `RoleGuard`/`RolePolicy`
→ `OwnershipGuard` (path variables only) → `SessionOwnership` (body/query ids)
→ service checks.

Priorities, in order:
1. Cross-account access (BOLA/IDOR), especially ids in request **bodies** and
   query strings, which `OwnershipGuard` does not read. A gym, coach or client
   acting on another tenant's packages, classes, bookings, positions, health
   records, Tokens or conversations.
2. Money: booking/package/membership/class purchases, Tokens, refunds, payouts,
   promo and loyalty redemption — negative/zero amounts, double spend under
   concurrency, replay of QR credentials and webhooks.
3. Authentication: sessions, reset, Google sign-in, Strava/WHOOP OAuth state.
4. Stored content rendered by the React frontend (links, images) and file
   uploads (`data:` URLs → R2).

Already found and fixed in the 2026-10-22 audit (re-verify, do not re-report
as new unless still exploitable): SA-01..SA-15 in `security-findings.md`.

Known and accepted: card payments are simulated in development
(`fitlink.payments.allow-simulated=true`); production refuses them.
