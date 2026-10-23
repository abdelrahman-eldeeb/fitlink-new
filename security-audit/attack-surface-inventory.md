# FitLink — attack-surface inventory

Built 2026-10-22 from the code, not the design documents. The machine-readable
list of every mapping (method, path, handler, path variables, request
parameters, whether a body is read) is `baseline/endpoints.json`, produced by
`baseline/` tooling over every `@RestController` (≈412 `/api` mappings; the
regex extractor is approximate, so treat a count as ±a few). This file is the
security reading of it: who can call what, what pins ownership, where money and
private data move, and what tests already hold each area.

## 1. How a request is decided

```
TLS (deployment) ─► RequestSizeLimitFilter ─► CorrelationId ─► TokenAuthenticationFilter
   ─► SecurityConfig route rules ─► IdempotencyFilter ─► RoleGuard ─► OwnershipGuard ─► controller ─► service checks
```

| Layer | Decides | Fails | Source |
|---|---|---|---|
| `SecurityConfig` | public vs authenticated vs admin by route; CORS; headers (HSTS, CSP `default-src 'none'`, frame deny, no-referrer, Permissions-Policy); stateless, no cookies, CSRF n/a (header token) | 401 / 403 | `common/config/SecurityConfig.java` |
| `TokenAuthenticationFilter` + `AuthSessionService` | bearer token → `auth_sessions` row (SHA-256 of a 32-byte random token), 30-day sliding / 90-day absolute, revocation, suspended staff kept for the scanner only | anonymous | `auth/` |
| `RoleGuard` / `RolePolicy` | ~157 ordered `(method, pattern) → roles` rules; **no rule = refused** | 403 | `auth/web/RolePolicy.java` |
| `OwnershipGuard` | path variables: `userId` self-only; `clientProfileId` by relationship (completed session, live package, class taught, membership); `coachProfileId`/`gymId` owner (+ public GET allowlists, + employing-gym routes); ~30 resource ids loaded and compared | 404 | `auth/web/OwnershipGuard.java`, `AccessLinkRepository` |
| `SessionOwnership` | ids that arrive in a **body or query** — claimed, then verified against the session | 404 | `auth/service/SessionOwnership.java` |
| Service checks | everything the guards cannot see: a body's resource id belonging to the caller, state machines, money | 409 / 400 | per service |

**Structural limits (by design, stated in the code):** `OwnershipGuard` reads
path variables only, and passes a variable whose *name* it does not know.
Everything else depends on the service. The audit therefore traced by hand
every unknown path variable (15 outside `/api/admin`) and every body/query id
(44 endpoints, 40 request records) — see §4.

## 2. Public (no session) surface

| Endpoint | Abuse controls |
|---|---|
| `POST /api/auth/register/client`, `/register/coach` | coach: per-IP limiter (uploads); both: registration validator, document policy (magic bytes, 5 MB, pixel cap); **body cap now also on chunked bodies (SA-06)** |
| `POST /api/gyms/register` | creates a PENDING gym; **map link now validated (SA-08)** |
| `POST /api/auth/login/password`, `/google`, `/google/session`, `/google/link` | login limiter (5/account, 20/address per 15 min); Google ID token verified (signature, issuer, expiry, audience). `/google/session` & `/link` **made public (SA-07)** — they were called signed-out but refused |
| `POST /api/auth/forgot-password`, `/reset-password` | reset limiter (**own buckets now, SA-01**); generic response; token SHA-256 at rest (**SA-14**), 1 h, single use, revokes all sessions |
| `GET /api/fitness/{provider}/callback` | redirect only, completes nothing; single-use hashed `state` consumed by the signed-in `/complete` |
| `POST /api/fitness/strava/webhook` | Strava does not sign; every event re-read from Strava with the owner's token |
| `POST /api/fitness/whoop/webhook` | HMAC-SHA256 over timestamp + raw body, freshness window |
| `POST /api/payments/webhook` | provider signature (`MessageDigest.isEqual`), event de-duplication table |
| `GET /api/specialties`, `/api/hero-slides`, `/api/gyms/directory` | read-only catalogue |

## 3. Areas, roles, and what is sensitive

| Area (prefix) | ~Mappings | Callers | Sensitive data / side effects | Ownership pin | Tests holding it (examples) |
|---|---|---|---|---|---|
| `/api/admin/**` | 106 | ADMIN (route rule) | everything; payouts, refunds, approvals, national-ID reveal (audited), suspensions | role | `PayoutOverrideIT`, `CoachNationalIdIT`, `SuspensionAppealIT` |
| `/api/clients/{clientProfileId}/…` | 54 | client self; coach/gym by relationship | health notes/metrics/PDFs, progress, diet & grocery, bookings, packages, Tokens wallet & purchases, loyalty | `clientProfileId` relationship rule; My Health narrower (upcoming session or live package + client switch) | `OwnershipRelationshipIT`, `ClientsClosedByDefaultIT`, `MyHealthIT`, `TokenCurrencyIT` |
| `/api/coaches/{coachProfileId}/…` | 69 | coach owner; public GET allowlist; employing gym on 6 routes | earnings, templates, plans, certificates, availability, packages | `coachProfileId` + allowlists | `CoachCatalogueIT`, `OwnershipGuardAffiliatedGymTest` |
| `/api/gyms/{gymId}/…` | 40 | manager; public GET allowlist | classes, memberships, roster, hiring, revenue split, invitations | `gymId` manager | `GymCatalogueIT`, `GymTourIT` |
| `/api/bookings/**` | 19 | client/coach/gym by booking | create (money), cancel/refund, complete, reassign, notes | `bookingId` visibility; body `clientProfileId` via `SessionOwnership` | `BookingLifecycleIT`, `BookingPriceIT`, `BookingSlotConcurrencyIT`, `ReverifyBodyIdProbeIT` |
| `/api/client-packages/**`, `/api/client-memberships/**`, `/api/classes/**`, `/api/class-registrations/**` | 20 | client buys; coach/gym operate | purchases (money), assignment, attendance | resource visibility + body via `SessionOwnership`; **assignment now gym-scoped (SA-04)** | `DuplicatePurchaseConcurrencyIT`, `ClassLifecycleIT`, `PackageDeliveryIT` |
| `/api/qr/verify`, `/api/users/{userId}/qr/**` | 2+ | scanner staff; holder | settles escrow, loyalty, entry | signed credential, scanner authorisation, single use | `QrRedemptionConcurrencyIT`, `QrPayoutIT` |
| `/api/disputes/**`, `/api/penalty-charges/**` | 7 | parties; admin resolves | refunds, strikes, debt | raiser from session, buyer only, admin route | `DisputeAuthorshipIT`, `OutstandingDebtIT` |
| `/api/conversations/**` | 5 | the package's client and coach | messages | `conversationVisibleTo`, writability from package | `PackageMessagingIT` |
| `/api/fitness/**` | 28 | the account | Strava runs & routes, WHOOP health | `requireOwnUserId`; `runId` owner | `MyRunsIT`, `OAuthStatePurgeIT` |
| `/api/events/stream` | 1 | any signed-in | live notifications (SSE, header token — never URL) | per-session channel, closed on revoke | `LiveEventsIT` |

## 4. Body / query ids traced (OwnershipGuard cannot see these)

Verified safe: booking `clientProfileId`/`clientPackageId`/`clientMembershipId`
(session + owner checks), all purchases, ratings, inquiries, promo validate,
class registration, reschedule propose/approve (party from session, slot must
be the booking coach's), diet/grocery saves (package with this coach required),
health annotations, penalty appeals, waitlist offers (reuse booking checks),
template apply (`findOwned`), loyalty redeem (locked, session client), fitness
`userId` params.

**Not safe at baseline, fixed:** `AssignPackageCoachRequest.coachPackageId`
(SA-04), `CreateClassScheduleRequest.coachProfileId` (SA-02),
`ReassignCoachRequest.coachProfileId` (SA-03),
`SendInvitationRequest.positionId` (SA-05).

## 5. Money paths

| Path | State change | Integrity controls |
|---|---|---|
| Booking / class / package / membership purchase | CONFIRMED + HELD payment, Tokens debit | server-side price; row locks; unique constraints; idempotency keys; **card now refused without a gateway (SA-09)** |
| Token purchase | gateway checkout → verify / webhook → credit once | real-gateway gate, amount/currency match, event de-dup, 8-way race test |
| Escrow release, refunds, payouts | admin; QR scan | `lockSingleton`, `FOR UPDATE`, double-pay races fixed (§6i), per-share hold/release |
| Penalty pay-off | clears debt | card + reference; **reference was unverified — now refused without a gateway (SA-09)** |
| Loyalty perks, promo codes | points / discounts | perk and client row locks, redemption limits |

## 6. Mobile (iOS, Capacitor 8) and web

- Token in `localStorage` (WKWebView sandbox on iOS); API client attaches it only to `VITE_API_BASE_URL`.
- No `dangerouslySetInnerHTML`/`eval`; two constant `innerHTML` uses.
- Redirect targets (`authorizationUrl`, `checkout.redirectUrl`) come from the backend; no user-controlled navigation parameter.
- Stored URLs rendered as links: `googleMapsUrl` on 3 screens (**SA-08**, now sanitised); health PDFs via server-signed URLs.
- `capacitor.config.ts` refuses a non-https `CAP_SERVER_URL`; **release guard added (SA-11)**.
- Android: not present in the repository. HealthKit plugin: iOS only.

## 7. Implemented vs planned

Implemented and reviewed: everything above; R2 storage; Strava (real + mock);
WHOOP (real provider written from docs, never called; mock); Google sign-in;
QR; Tokens; banners; leaderboards; 360° tour (admin-written, published read).

Present only as a mock / seam (no live provider exists to test): **Paymob**
(`MockPaymentProvider` only), email (`UnconfiguredEmailProvider`), SMS,
Firebase (no code), Google Calendar (an event id is stored; no API client).
AI companion: frontend-only, no model or tool execution connected — no
prompt-injection surface exists yet.
