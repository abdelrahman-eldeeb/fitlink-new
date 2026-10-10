# WHOOP / My Health — developer guide and activation checklist

Phase **cg**, built 2026-10-08, before FitLink had WHOOP API access. Everything in FitLink is built
and tested against a DEV_ONLY mock. What is left once access arrives is configuration plus one
check against a real account. No redesign or restructuring.

---

## 1. What was implemented

- **Client:** Profile → My Progress → **My Health** shows recovery, HRV, resting heart rate,
  sleep duration, sleep performance, day strain (marked "today" while the day is still going),
  the last workout, the last 7 days, and "Last updated". It has a **Connect / Reconnect / Refresh /
  Disconnect WHOOP** panel and a **"Share My Health with my coaches"** switch, which is **off** by
  default.
- **Every state:** not connected · server has no WHOOP · first import running · populated · stale
  data ("Not recent", newest measure older than 48 h) · no recent data · connection expired ·
  access revoked in the WHOOP app · WHOOP down or rate-limited. Stored data stays on screen during
  the last three, with the problem stated above it. If FitLink itself can't load My Health, the
  page still shows "Your FitLink account is still working normally".
- **Coach:** "My Health" on the client's profile (`coach/ClientDetail`), and **"Client's health"**
  on every upcoming session in My Bookings. That second one is the pre-session view, because under
  FL-17 a coach whose only link to the client is an upcoming 1:1 session can't open the full
  profile. Coaches see the snapshot and "Last updated", never the connection details, tokens or
  raw data.
- **Backend:** OAuth 2.0 on the existing `fitness` module, AES-GCM token storage, a provider
  abstraction, a normalized health model, sync (on connect, on Refresh, on a schedule, on webhook),
  a signed-webhook endpoint, the access rule, a DEV_ONLY mock, and production refusing to start with
  the mock on.

## 2. Where it lives

| Layer | Files |
|---|---|
| Abstraction | `fitness/provider/HealthFitnessProvider.java` (the HealthDataProvider), `ProviderHealth.java` (FitLink's normalized records) |
| Real WHOOP | `fitness/provider/RealWhoopProvider.java` (the only class that calls api.prod.whoop.com), `WhoopMapper.java` (WHOOP JSON → FitLink, webhook HMAC) |
| DEV_ONLY mock | `fitness/provider/MockWhoopProvider.java`, `controller/MockWhoopController.java`, marker `DevOnlyProvider` |
| Sync | `fitness/service/HealthSyncService.java` |
| Reads + access | `fitness/service/MyHealthService.java`, `OwnershipGuard.mayReadSharedHealth`, `AccessLinkRepository.clientsWithUpcomingSessions / clientsWithLivePackages`, `RolePolicy` |
| Webhooks | `fitness/service/WhoopWebhookService.java`, `controller/WhoopWebhookController.java` |
| API | `controller/MyHealthController.java`, plus the shared `FitnessConnectionController` (`/api/fitness/whoop/connect | callback | complete`, `DELETE /api/fitness/whoop`) |
| Data | `db/phase_cg_my_health.sql`: `health_days`, `health_workouts`, plus columns on `fitness_connections`, `trace_id` on `fitness_webhook_events`; entities `HealthDay`, `HealthWorkout` |
| Frontend | `components/MyHealth.tsx` (client), `CoachMyHealth.tsx` (coach), `HealthMetrics.tsx` (shared numbers), `lib/myHealth.ts` (state mapping), `api/fitness.ts`, `pages/client/Health.tsx`, `pages/coach/ClientDetail.tsx`, `pages/coach/MyBookings.tsx` |

## 3. Environment variables (backend only)

| Variable | Default | Notes |
|---|---|---|
| `WHOOP_ENABLED` | `false` | `true` turns on `RealWhoopProvider`. |
| `WHOOP_MOCK_ENABLED` | `false` | DEV_ONLY mock; **production refuses to boot with it on**. |
| `WHOOP_CLIENT_ID` | — | From the WHOOP developer dashboard. |
| `WHOOP_CLIENT_SECRET` | — | **Secret.** Also verifies webhooks. Never in the frontend, iOS app, database or Git. |
| `WHOOP_REDIRECT_URI` | blank → `{FITLINK_BACKEND_BASE_URL}/api/fitness/whoop/callback` | Must exactly match a Redirect URL registered at WHOOP. |
| `WHOOP_SCOPES` | `offline read:profile read:cycles read:recovery read:sleep read:workout` | The one central list (see §5). |
| `WHOOP_API_BASE_URL` | `https://api.prod.whoop.com/developer` | |
| `WHOOP_AUTHORIZATION_URL` / `WHOOP_TOKEN_URL` | `…/oauth/oauth2/auth` / `…/oauth/oauth2/token` | |
| `WHOOP_INITIAL_IMPORT_DAYS` | `30` | How far back the first import reads. |
| `WHOOP_SYNC_EVERY_HOURS` | `3` | The schedule re-syncs connections older than this. |

`fitlink.crypto.token-key` (existing) encrypts the tokens. Back it up, and rotate only by
re-encrypting.

## 4. Where the credentials go

- **Local:** `src/main/resources/application-local.properties` (gitignored) already has the lines.
  Uncomment `fitlink.fitness.whoop.client-id`, `…client-secret` and `…enabled=true`, and remove
  `fitlink.fitness.whoop.mock-enabled=true`.
- **Production:** set the variables in §3 on the host. `ProductionSafetyCheck` refuses to start if
  `WHOOP_ENABLED=true` and either key is blank, or if the mock is on.

## 5. Scopes

`offline` gives a refresh token. `read:profile` is used only for the WHOOP `user_id` that webhooks
name; the name and e-mail it also returns are dropped. `read:cycles`, `read:recovery`,
`read:sleep` and `read:workout` feed the metrics. **`read:body_measurement` is deliberately not
requested**, because FitLink keeps the client's own height and weight log. To change the list,
edit `WHOOP_SCOPES` only.

## 6. OAuth flow

1. The app calls `POST /api/fitness/whoop/connect`. The server issues a single-use state bound to
   the client and returns WHOOP's consent URL.
2. The client grants access at WHOOP, and WHOOP redirects the browser to
   `GET /api/fitness/whoop/callback` (public).
3. The callback **only** redirects to `/client/health?provider=WHOOP&status=authorized&code&state`.
   It never connects anything, because it has no session.
4. The signed-in app posts `POST /api/fitness/whoop/complete {code, state}`. The state must belong
   to this session's user. Then the code is exchanged, `GET /v2/user/profile/basic` gives the WHOOP
   `user_id`, and the tokens are stored encrypted. One WHOOP account can link to only one FitLink
   account.
5. The first import runs, and My Health opens on the client's data.

**Refresh:** WHOOP refresh tokens rotate and die on use. `freshAccessToken` re-reads the
connection row under a lock and uses a token another request just obtained instead of refreshing
twice. `FitnessConnection` is `@DynamicUpdate` so a stale copy can't write old tokens back.

**Disconnect:** revokes at WHOOP (`DELETE /v2/user/access`), deletes the connection, and **deletes
every stored health row**.

**Reconnecting a different WHOOP account** also deletes the old rows and turns sharing off.

## 7. Client authorization

All `/api/fitness/**` routes are CLIENT-only (`RolePolicy`), and the user always comes from the
session (`SessionOwnership`). A client can't name another account.

## 8. Coach authorization

`GET /api/clients/{clientProfileId}/health/wearable` is checked at three layers:
- `RolePolicy` lets only COACH call it.
- `OwnershipGuard.mayReadSharedHealth` applies its own, narrower rule here, never the general
  client-access rule.
- `MyHealthService` checks the rule again, confirms the profile is a client, and then checks the
  client's sharing switch and that the connection is healthy.

Anyone else gets 404, including admins (who see connection state only, never the numbers, by the
owner's rule), gyms, other clients and unrelated coaches.

## 9. Individual sessions

A booking with this coach that is `CONFIRMED`, payment `CONFIRMED`, coach assigned, and
`scheduled_end > now`. Access ends when the session ends. Completed, cancelled and no-show sessions
give nothing (owner, 2026-10-08).

## 10. Package sessions

A live `client_packages` row with this coach: payment `CONFIRMED`, coach assigned and it is this
coach, not past `expires_at`, sessions left, not refunded in full. A booking taken on a package is
also a booking, so it counts under §9 while it is still ahead.

## 11. Health data model

The provider maps WHOOP JSON into `ProviderHealth.{Cycle, Recovery, Sleep, Workout}`, and
`HealthSyncService` stores them:
- **`health_days`**: one row per WHOOP cycle. It holds strain and heart rate, the recovery scored
  for the day (score, HRV RMSSD, resting HR, SpO₂, skin temperature), and the main sleep that ended
  it (duration = light + slow-wave + REM, time in bed, performance, efficiency, respiratory rate).
  Naps are not stored.
- **`health_workouts`**: sport, start and end, strain, heart rate, kJ, distance.

Only `score_state = SCORED` gives numbers; anything else stays null, never zero. The API returns
`MyHealthResponse` / `CoachHealthResponse` with a `HealthSnapshot`, and neither type has a field
that could carry a token or raw JSON. `MyHealthService.preSessionSnapshot` is the method an
upcoming-session screen should call. Any future interpretation layer belongs beside it, reading
`HealthSnapshot`, and must not be built into it.

## 12. Synchronization

- **On connect:** 30 days back.
- **Refresh:** rate-limited to 6 per 15 minutes per client.
- **Hourly schedule:** syncs connections not synced in the last 3 h, on one instance
  (`SchedulerLock`).
- **Webhooks:** any `*.updated` event triggers one re-sync of that member per 20-second pass.
  `sleep.deleted` and `recovery.deleted` (the `id` is the sleep's UUID in v2) clear that night and
  its recovery; `workout.deleted` deletes the workout.

Each pass re-reads from 3 days before the last good one, because WHOOP rescores late. All writes
are upserts. A sync that ends after a Disconnect writes nothing. Pages read only stored data, so a
coach opening a client never calls WHOOP.

**Webhook trust:** `X-WHOOP-Signature` = base64(HMAC-SHA256(client secret,
`X-WHOOP-Signature-Timestamp` + raw body)), with a timestamp within ±5 minutes. Retries carrying
the same `trace_id` are stored once. Events are kept only for connected members, capped at 100
pending each.

## 13. Where the real API is connected

All of it is in `RealWhoopProvider` + `WhoopMapper`, already written from WHOOP's published
documentation (developer.whoop.com: OAuth, API v2, webhooks; checked 2026-09-26 and 2026-10-08).
It is tested only against stubbed HTTP shaped like those docs (`RealWhoopProviderTest`,
`WhoopMapperTest`). **It has never talked to the real WHOOP API.**

## 14. Activation checklist (after WHOOP grants access)

1. **Dashboard** (developer-dashboard.whoop.com → your app):
   - Scopes: exactly the §5 list.
   - Redirect URL: `http://localhost:8080/api/fitness/whoop/callback`. If the dashboard refuses
     http/localhost, use a stable HTTPS tunnel `https://<name>…/api/fitness/whoop/callback` and set
     `fitlink.backend.base-url` to that origin.
   - Webhook URL, once there is a public HTTPS backend: `{base}/api/fitness/whoop/webhook`, model
     version **v2**.
2. **Keys:** enter them yourself in `application-local.properties` (§4). Never paste them into
   chat, code or Git.
3. **Restart** the backend. `GET /api/fitness/health` should answer `"available": true,
   "mock": false`.
4. **Connect** one real WHOOP account from My Progress → My Health. Check the consent screen lists
   only the §5 scopes, and that you land back on My Health with data.
5. **Check the state rule:** WHOOP documents state as "eight characters long". FitLink's state is
   longer. If the consent page refuses it, shorten what `OAuthStateService` issues **for WHOOP
   only** (one change).
6. **Compare** one real response of each collection (cycle, recovery, sleep, workout) with
   `WhoopMapper`, and check the numbers on screen against the WHOOP app for the same day.
   Particular points: time-zone handling of `start`/`end`; sleep duration (light + deep + REM);
   strain on today's open cycle.
7. **Webhooks:** with the URL registered, change something in WHOOP (for example log a workout)
   and confirm a `fitness_webhook_events` row with `provider='WHOOP'` reaches `DONE`.
8. **Disconnect** and confirm the rows are deleted and FitLink's access is gone in the WHOOP app.
9. **Production:** set the §3 variables. For WHOOP approval beyond sandbox (10 members), WHOOP needs
   a privacy-policy URL (blocker B8), one tested member, and brand-guideline compliance.

## 15. What still depends on WHOOP

- Real credentials, plus a registered redirect URL and webhook URL (§14 1–2).
- Confirming the real API matches the documented responses (§14 5–7). This is the only code that
  could need adjusting, and only in `WhoopMapper`/`RealWhoopProvider`.
- WHOOP approval beyond the 10-member sandbox, and a public HTTPS backend for webhooks (until then,
  the schedule and Refresh keep data current).
- Brand-guideline review of how "WHOOP" is shown, once WHOOP's guidelines are available to you.

## Testing it today (DEV_ONLY)

`fitlink.fitness.whoop.mock-enabled=true` (already set in `application-local.properties`, and in
the IT profile). Connect WHOOP on a dev server, and the DEV panel under My Health can then simulate
WHOOP down, revoked access, an expired grant and a new workout (sent as a signed webhook). The data
is invented, labelled "DEV_ONLY · simulated WHOOP data", and stays in memory until a client on a
dev server connects.
