# Strava for My Runs: configuration and activation

My Runs (Client Profile → My Progress → My Runs) stores each client's runs in
FitLink's `runs` table. Strava only supplies them. Built 2026-10-07 (phase_cf)
without Strava API access: the live integration has **not** run against
strava.com yet.

## Settings

All are in `application.properties` as `${ENV_VAR:default}`. Set them as
environment variables in production. Never commit real values.

| Environment variable | Default | What it does |
|---|---|---|
| `STRAVA_ENABLED` | `false` | `true` selects `RealStravaProvider` (strava.com) |
| `STRAVA_MOCK_ENABLED` | `false` | With `STRAVA_ENABLED=false`, selects the in-memory `MockStravaProvider`. On in `application-local.properties`. The prod profile refuses to start with it on |
| `STRAVA_CLIENT_ID` | blank | From strava.com/settings/api |
| `STRAVA_CLIENT_SECRET` | blank | Same page. Server-side only |
| `STRAVA_REDIRECT_URI` | blank → `{FITLINK_BACKEND_BASE_URL}/api/fitness/strava/callback` | Its host must be the app's "Authorization Callback Domain" |
| `STRAVA_WEBHOOK_VERIFY_TOKEN` | blank | Any long random string (`openssl rand -hex 24`). Webhook handshake is refused while blank |
| `STRAVA_WEBHOOK_SUBSCRIPTION_ID` | blank | The id Strava returns when the subscription is created; events for any other id are ignored. Required in production once Strava is enabled |
| `STRAVA_INITIAL_IMPORT_DAYS` | `365` | How far back the first import reads |
| `RUNS_KEEP_AFTER_DISCONNECT` | `true` | Owner rule: runs stay after disconnect / revoke. `false` deletes that client's Strava runs |
| `RUNS_KEEP_SOURCE_DELETED` | `true` | Owner rule: a run deleted on Strava is hidden but kept. `false` deletes it |

With `STRAVA_ENABLED=true`, the prod profile refuses to start unless client id,
secret, verify token and subscription id are all set. So in production the
order is: deploy with the first three, create the subscription (step 4 below),
then add the id and restart. Until then you can run with only the first three
set by keeping the prod profile off for that first deploy, or create the
subscription from a staging backend that has the same domain.

**Strava terms (decide before applying for production access).** Strava's API
Agreement says "No Strava Data shall remain in your cache longer than seven
days", and deletions on Strava are expected in your app within 48 hours. Both
`RUNS_KEEP_*` set to `false` follows that for disconnect and delete. Keeping
runs for longer than 7 days is not configurable; it is how My Runs works.

## Trying everything without Strava (mock)

Local runs already use the mock (`fitlink.fitness.strava.mock-enabled=true` in
`application-local.properties`). Restart the backend, sign in as a client, then:

1. My Progress → **My Runs** → **Connect Strava**. The mock "consent" returns
   straight to FitLink. Six runs are imported (the mock athlete also has a ride,
   which is skipped, and a 400-day-old run outside the import window).
2. Open a run: route map, distance, time, pace, speed, elevation, heart rate.
3. **Development: simulated Strava** panel (only shown with the mock):
   **New run** / **Edit newest** / **Delete newest** each change the mock and send
   the webhook Strava would send (CREATE / UPDATE / DELETE), through the real
   webhook path. **Revoke access** simulates the user withdrawing access on
   strava.com: the next sync says "reconnect".
4. **Sync now** re-imports (no duplicates). **Disconnect**: runs stay. Connect
   again: nothing is duplicated, new runs come in.

Each FitLink account gets a stable mock athlete (900000000 + user id). Mock
data lives in memory and resets when the backend restarts.

Automated: `MyRunsIT` (15), `MyRunsRetentionIT` (2), `MyRunsWithoutStravaIT` (1),
`RealStravaProviderTest` (stubbed strava.com), `StravaProviderSelectionTest`,
`RunCalculationsTest`; frontend `tests/runs`.

## Activation, once you have Strava API access

1. At https://www.strava.com/settings/api create the app. Set **Authorization
   Callback Domain** to the backend's host (e.g. `api.fitlink.example`;
   `localhost` for local).
2. Set `STRAVA_ENABLED=true`, `STRAVA_MOCK_ENABLED=false`, `STRAVA_CLIENT_ID`,
   `STRAVA_CLIENT_SECRET`, `STRAVA_WEBHOOK_VERIFY_TOKEN` (and
   `STRAVA_REDIRECT_URI` if the callback is not on `FITLINK_BACKEND_BASE_URL`).
   Locally, also remove `mock-enabled=true` from `application-local.properties`.
3. Restart. Connect a real Strava account in My Runs; check the runs import.
4. Create the webhook subscription once (the backend must be reachable from
   the internet over HTTPS; Strava calls the GET handshake first):
   ```bash
   curl -X POST https://www.strava.com/api/v3/push_subscriptions \
     -F client_id=$STRAVA_CLIENT_ID -F client_secret=$STRAVA_CLIENT_SECRET \
     -F callback_url=https://<backend-host>/api/fitness/strava/webhook \
     -F verify_token=$STRAVA_WEBHOOK_VERIFY_TOKEN
   ```
   Put the returned `id` in `STRAVA_WEBHOOK_SUBSCRIPTION_ID` and restart.
5. Record a run on Strava; it should appear in My Runs within about 20 seconds
   (events are processed every 20 s). Edit and delete it to check UPDATE/DELETE.
6. A new Strava app is limited to one connected athlete until Strava approves
   it for more; apply for that in Strava's developer settings.

## How connecting works (security)

Strava redirects the browser to `/api/fitness/strava/callback`, which has no
FitLink session, so it does not complete anything. It hands `code` and `state`
back to the app (`/client/health?status=authorized&…`). The signed-in app posts
them to `POST /api/fitness/strava/complete`, and the server accepts them only if
the state was issued to that same signed-in user. That stops a consent link
sent by someone else from linking a Strava account to the wrong FitLink
account. Webhook events are unsigned, so the server never takes content from
them. It re-reads every activity from Strava with the owner's token, applies a
delete only on a 404, and removes a connection on "deauthorized" only when
Strava actually refuses the refresh token. It keeps events only for connected
athletes, de-duplicates them, and deletes settled events after 30 days.

## Where things are

Backend `fitness/`: `provider/StravaProvider` (interface), `RealStravaProvider`
(the only class that calls strava.com), `MockStravaProvider`,
`RunActivityTypes` (which Strava types are runs); `service/StravaSyncService`
(import, idempotent upsert), `StravaWebhookService` (receive + process),
`RunService` (reads), `FitnessConnectionServiceImpl` (OAuth, tokens,
disconnect); `controller/RunController`, `StravaWebhookController`,
`MockStravaController` (mock only). Migration `db/phase_cf_my_runs.sql`.
Frontend: `components/MyRuns.tsx`, `components/map/RouteMap.tsx`,
`lib/runFormat.ts`, `pages/client/Health.tsx` (views `runs` / `run`).
