# FitLink — Handoff

Rewritten **2026-08-25**, restructured **2026-09-02** when the security brief
was finished, and again later that day when the frontend was finally checked
against the role policy (§6s–§6t) and CI was set up. **§0.2a was added last,
on 2026-09-02**, after an audit of everything the brief did not cover. Purpose:
let a fresh session get productive without re-deriving the codebase. Last
updated **2026-10-05** — **start at the START HERE block, then §0.000000000000000000000** (nine trainee utility screens, pushed), §0.00000000000000000000 (trainee profile / progress / diet + FitLink avatars, phase_cc, pushed), §0.0000000000000000000 (client UI redesign + Explore discovery facts, pushed), §0.000000000000000000 (360° gym tour, phase_cb, pushed), §0.00000000000000000 (R2 object storage, pushed), §0.0000000000000000 (location-aware discovery + Explore maps, pushed), §0.000000000000000 (Explore leaderboards, pushed), §0.00000000000000 (home-page banners EN/AR, pushed), §0.0000000000000 (WHOOP, open, paused before code), §0.000000000000 (package messaging + live push, pushed), then §0.00000000000 (Token revenue audit), then §0.0000000000 (FitLink Tokens + cash removed), then §0.000000000 (admin payout hold / override / send to client), then §0.00000000 (payouts, ledger, package sessions), then §0.0000000 (external bookings), §0.000000 (classes) and §0.00000 (booking lifecycle), then §0.00.

> **Read §0 and §0.4, then stop and `graphify query "<your question>"`.** The
> rest of this file is reference — read the section your task points at, not the
> whole thing. The knowledge graph is faster than grep for "where does X live";
> see §9.

---

## ▶ START HERE — state at 2026-10-05 (read this block, then only what your task needs)

**▶▶▶▶▶▶▶▶▶▶ NEWEST (2026-10-24) — security audit 2026-10-22 MERGED locally, NOT pushed.** Owner approved
merging both audit branches as-is (same-package rule for gym assign-coach kept). Backend `dd6d6d5`, frontend
`cd8b717`, fast-forwarded from the `security-audit-2026-10-22[-frontend]` worktree branches. Entry point:
`security-audit/security-audit-report.md` (findings SA-01..17, remediation-log, verification-report, evidence).
Behaviour changes: card sales 503 outside dev until a gateway exists (`CardPaymentGate`); gym assign-coach only
for a pending package, own approved coach, same type/delivery/sessions/duration; class creation, booking
reassignment and invitations only with own coaches/positions; Maps links https Google only; Spring Boot 3.5.16.
Owner manual items: Paymob (SA-09), rotate dev Postgres password (SA-12), `npm run ios:release` before every
App Store archive (SA-11). **Restart the backend** (Boot upgrade). Push backend first when approved.

**▶▶▶▶▶▶▶▶▶ 2026-10-13 — FitLink AI showcase: the 14 planned features as interactive previews.
FRONTEND ONLY, pushed 2026-10-16.** Owner brief "frontend-first implementation of 14 upcoming features" for gym/partner
pitches. 0 specialists (no API, auth, data or business-rule change; call surface unchanged). Production AI deferred.
- Entry: existing chat → "Explore FitLink AI" row (empty chat) or the grid icon in the header → overview → directory
  (viewer's category first, all three reachable) → preview. "Present" = presentation mode: full screen, Previous/Next
  across all 14, wide previews (vault, cross-pass, forecast, floor) open full screen, "Exit presentation" back to chat.
- Code: `src/lib/ai/showcase/` (registry: same ids as `capabilities.ts`, all still `planned`; in-memory store with
  per-preview state + Reset; one pure, deterministic module per feature with typed contracts and a `demo…Source`
  the screen talks to: replace the source to go live), `src/components/ai/showcase/` (Showcase shell, kit, 14 screens
  in `features/`). Chat/companion edits: header + entry row, `showcase.useOwner` beside `conversation.useOwner`.
- **Bilingual EN/AR + RTL (owner asked the same day).** Screen labels: `aiShowcase.*` in translation.json (791 keys
  each). Demo content and rule-written sentences: `{ en, ar }` values (`lib/ai/showcase/text.ts`) inside the demo
  sources, picked by the app language; rules return codes/numbers where wording varies. Charts and the floor map
  stay left-to-right; meters, lists and arrows mirror. Voice to plan reads **Arabic notes too** (own patterns,
  diacritics and Arabic digits handled); style drafts compose in the app language. All Arabic is Claude's: get a
  native read before showing Arabic-speaking partners. Every number is demo data, labelled (Demo data /
  Simulated / Planned integration); no screen claims real analysis, accuracy, savings or a connected integration.
- Verified: tsc, build, **147 tests** (42 in `tests/ai/showcase.test.ts`: registry↔capabilities, store, every rule
  module, every demo text has EN+AR, Arabic notes read the same as English, Arabic drafts), i18n check (only the pre-existing moreSessions plurals), call surface unchanged. Walked in a `zz-ai`
  harness with every `/api` call refused (deleted, launch.json reverted): all 14 open; full flows scripted for each
  (swap/compare/undo, rest plan, vault compare + simulated factor, vibe ranking, cross-pass maths, partner invite,
  voice transcript → review → apply, engagement send/review, video seek/notes/approve, style traits change draft,
  forecast scenarios/compare, equipment usage/issue/service/manual, pricing arithmetic, floor periods/zones);
  0 API calls from the previews; presentation 1→14; EN light 375 px, AR dark gym; page scroll kept on close.
  After the Arabic pass, all 14 opened and driven by script in AR light (client) and EN dark (coach): no raw keys,
  no `{{…}}`, no English left in Arabic and no Arabic in English.

**▶▶▶▶▶▶▶▶ 2026-10-12 — no package credit on or after the package's expiry date (owner rule).
BACKEND + FRONTEND, pushed 2026-10-12 (0f5bbfd / 70b19db).** 0 specialists (tightening an entitlement rule; no new access).
- Found while checking "package credit missing from Explore": not an Explore bug — booking #24 was an ONLINE slot
  and the package is IN_PERSON-only (rule unchanged). But the server only checked expiry against *now*, so a
  package expiring 19 Oct 00:00 could pay for a 19 Oct session. Owner: "cannot use package credits on date that
  package expires".
- `ClientPackage.coversSessionOn(LocalDate)` = no expiry, or session date before the expiry DATE (expiry is
  midnight opening that date; compared by date so any time of day closes the whole date). Enforced in
  `ClientPackageServiceImpl.requireValidCredit` (new `sessionDate` arg; BookingServiceImpl passes the slot date)
  and in `RescheduleServiceImpl.propose` for package bookings (both roles). Message from
  `ClientPackageServiceImpl.packageEndsBefore`. Scan/walk-in paths already check against now (same day).
- Frontend: `lib/packageDelivery.coversSessionDate`; ConfirmBooking drops such packages and shows
  `client.confirmBooking.packageEndsBefore` (EN+AR, Arabic by Claude) instead of silently hiding the option.
- Tests: `it/PackageExpiryDateIT` (6: expiry date refused + nothing booked, day before allowed, later refused,
  mid-day expiry closes the date, no expiry, reschedule onto expiry refused / earlier allowed). Fixture package
  (`Fixtures.coachPackage`) and `PackageDeliveryIT`'s own package now last 60 days — both were 30 days against
  fixture slots on day 30, i.e. exactly the expiry date. Targeted run green: PackageExpiry, PackageDelivery,
  PackageSessionReservation, SuspendedPackageWorkCarriesOn, BookingLifecycle, BookingPrice, DebtBlocksWhatIsPaidFor,
  PackageMessaging. Full `./mvnw -o -Pit clean verify` before push: BUILD SUCCESS, 682 IT, 0 failures. Frontend tsc, 105 tests (+3), i18n, call surface unchanged.
  Checked in a harness as the owner's client (temp session row, deleted): Oct 19 in-person slot → no Package
  option + the note. Local DB: 0 confirmed bookings already violate the rule. **Restart the backend.**

**▶▶▶▶▶▶▶ NEWEST (2026-10-11) — FitLink AI companion + chat, phase 1 (FRONTEND ONLY, pushed 2026-10-12 in 70b19db).** Owner brief
"FitLink AI: persistent floating avatar + expandable chatbox" + a draft screenshot (greeting bubble shows only when
the app opens). 0 specialists (no API/auth/data change; call surface unchanged). **No AI is connected**: every
message gets the honest `ai.notConnected` notice; no request is made.
- `components/ai/FitLinkMascot.tsx`: layered SVG robot (white body, teal headphones/leaf, navy visor, FL tile, a
  dumbbell in each hand), moods idle / happy (tap: squash-hop + wave + smile) / chat / thinking (only while a real
  handler is pending) / listening (reserved for voice) / settle. Animations `.fl-ai-*` in index.css; reduced motion
  stops every loop (expressions still change). No image asset exists: replace the art by swapping this component.
- `components/ai/FitLinkAI.tsx`: mounted in Client/Coach/Gym layouts, renders only on the signed-in role's own home
  (`lib/ai/entities.showsCompanion`, role from `useAuth`, never from the caller). Absolute inside `.app-shell`
  (fixed while `.app-scroll` scrolls, stays in the 430 px column, no layout space), bottom = `GLASS_NAV_TOP` (new
  exports in BottomNav, the bar now uses them too) + 4 px, z-40. Greeting once per launch (module flag), hides
  after 6 s, on scroll, or on open. Tap → 280 ms reaction → chat; repeated taps open one panel.
- `components/ai/FitLinkAIChat.tsx`: one panel for all roles, on the shared `Dialog` (focus trap, Escape =
  minimize). Compact = side panel from the right over a dimmed page (inside the shell, also on desktop); Full
  screen = whole shell. Minimize keeps the unsent text, Close clears only it, "Start over" clears the conversation.
  Welcome + 5 suggestions per entity (`ai.<entity>.*`), status line "AI isn't connected yet" (never a fake
  online), Enter sends with a mouse / new line on touch, Shift+Enter new line, visualViewport keyboard inset,
  renderers ready for actions / recommendations / workout-plan / confirm parts.
- `lib/ai/conversation.ts` (in-memory store keyed `userId:entity`, no localStorage; `setConversationHandler` is the
  one seam for real AI), `lib/ai/capabilities.ts` (registry of the 14 planned capabilities, all `planned`, none
  operational; `isOperational` = connected + execute), `lib/ai/context.ts` (entity/route/screen only — a hint,
  never authorization).
- Verified: tsc, build, **102 tests** (+14 `tests/ai`), i18n check, call surface unchanged. Walked in a `zz-ai`
  harness (deleted, launch.json reverted): client EN light 375 px (position 4 px above the bar, greeting, tap →
  one panel, empty refused, suggestion + placeholder, full screen 375×812, minimize keeps draft, close clears it,
  Escape, page scroll kept at 400), coach AR dark (RTL, coach chips), gym EN at 1024 px (gym chips, Enter sends,
  panel inside the shell, focus back to the companion, idle loops running, reduced-motion rule present).
- Notes: in RTL the companion stays bottom-right as briefed, where right-aligned section headings sit; new Arabic
  strings are Claude's; the mascot's soft shading is the one gradient in the app (character art, not UI).

**▶▶▶▶▶▶ 2026-10-11 — 360° tour blank on the phone: R2 CORS, fixed (config only, no code).** Phones load screens
from `https://app-dev.fitlinkapp.org` (since 2026-10-07); PSV fetches panoramas by XHR (WebGL needs CORS), and
the `fitlink-dev-public` bucket's CORS allowed only localhost:5173 / 127.0.0.1:5173 / capacitor://localhost.
Added `https://app-dev.fitlinkapp.org` (`npx wrangler r2 bucket cors set fitlink-dev-public --file …`, rule
otherwise unchanged); verified by curl + a browser fetch from that origin (type `cors`, 200). Panoramas are
served `immutable, max-age=1y` with no `Vary: Origin`, so a phone that cached the blocked copy may need the
app force-quit or reinstalled. **Any new origin that shows the tour (prod web domain, prod app) must be added
to the prod public bucket's CORS too.**

**▶▶▶▶▶ PUSHED 2026-10-11: backend `6f2b635`, frontend `3dff4f5`** — phase_cf (My Runs) + phase_cg (My Health) below.
Frontend iOS "remote screens" work (capacitor.config.ts, wrangler.jsonc, package.json/lock, docs/IOS.md, pbxproj,
public/offline.html, .env.example, .gitignore, vite.config.ts) is still UNCOMMITTED, deliberately left out.

**▶▶▶▶ NEWEST (2026-10-08) — My Health: WHOOP prepared end to end before API access (phase_cg).
BACKEND + FRONTEND, pushed 2026-10-11.** Guide + activation checklist:
**`WHOOP_ACTIVATION.md`**. 1 specialist (Security, targeted): no CRITICAL/HIGH. Fixed: F1 (sync racing a
disconnect re-wrote rows), F2 (a different WHOOP account kept the old rows and the sharing), F3 (coaches still saw
data after a revoke), F5 (the webhook limiter counted genuine deliveries). Left as notes: F4 (revoke on disconnect
reads the token without the lock; a swallowed 401 at worst) and F6 (mock trusts the member in the code; dev only).
- **Owner answers 2026-10-08 (supersede §0.0000000000000 decision 3):** a coach sees My Health while a CONFIRMED,
  paid **1:1 session with them is still ahead** (ends when it ends), or while a **live package** with them exists;
  AND the client's **"Share My Health with my coaches"** switch is on, which is **off by default**. Kept from
  2026-09-26: disconnect DELETES the health rows; admin never sees the numbers (404). Real provider **written from
  WHOOP's public docs**, never called (no keys).
- Backend: `HealthFitnessProvider` (abstraction) → `RealWhoopProvider` (`WHOOP_ENABLED`) / `MockWhoopProvider`
  (DEV_ONLY, `WHOOP_MOCK_ENABLED`, prod refuses); `WhoopMapper` (v2 JSON → `ProviderHealth`, HMAC); `HealthSyncService`
  (connect / Refresh / hourly schedule / webhook; upserts; writes nothing after a disconnect); `MyHealthService`
  (client view, coach view, `preSessionSnapshot`); `WhoopWebhookService` (signature + ±5 min, `trace_id` dedupe);
  `MyHealthController` (`GET /api/fitness/health`, `PUT …/health/sharing`, `POST /api/fitness/whoop/sync`,
  `GET /api/clients/{id}/health/wearable`), `WhoopWebhookController` (public), `MockWhoopController`. Guard:
  `OwnershipGuard.mayReadSharedHealth` + `AccessLinkRepository.clientsWithUpcomingSessions/clientsWithLivePackages`.
- **Two pre-existing concurrency bugs fixed in the shared token code** (they matter for WHOOP's rotating refresh
  tokens, found by `MyHealthIT.concurrentRefresh`): `freshAccessToken` now re-reads the row under PESSIMISTIC_WRITE
  (`entityManager.refresh`; with open-session-in-view a locked find returned the stale cached entity), and
  `FitnessConnection` is `@DynamicUpdate` (a stale copy's full-row UPDATE wrote spent tokens back). Also
  `StravaWebhookService` now reads only STRAVA events (the table is shared), and disconnect revokes for any provider.
- DB `phase_cg_my_health.sql`: `health_days`, `health_workouts`, `fitness_connections` + share_with_coaches /
  reauth_reason / sync_started_at / last_sync_error, `fitness_webhook_events.trace_id`, WHOOP allowed in the provider
  CHECKs of fitness_connections, oauth_states, webhook events. Applied to `deeebb` + `fitlink_it`, appended to the
  baseline (loads clean: 102 tables; CI threshold raised 98 → 102 in `.github/workflows/build.yml`).
- Frontend: My Progress hub row **My Health** → view `health` (`components/MyHealth.tsx`, every state, sharing switch,
  WHOOP panel, DEV panel), coach `ClientDetail` section + **"Client's health"** toggle on upcoming sessions in
  `coach/MyBookings` (FL-17 keeps the profile closed to upcoming-only 1:1 coaches, so the pre-session view lives on
  the booking). `CoachMyHealth.tsx` / `HealthMetrics.tsx` are separate files because the call-surface extractor works
  per file. WHOOP's OAuth return reuses `/client/health?provider=WHOOP`. New Arabic strings are Claude's.
- Verified: `MyHealthIT` 20 (auth, own/other client, upcoming / cancelled / completed / ended session, live / used up /
  expired / unpaid package, package session, unrelated coach, id change, gym 403, admin 404, NOT_CONNECTED, SYNCED,
  idempotent refresh, concurrent refresh, TOKEN_EXPIRED, REVOKED, API_ERROR + rest of FitLink up, NO_DATA,
  disconnect deletes, other-account reconnect, revoked hides from coaches, webhook signature / replay / dedupe /
  deletes / strangers), `RealWhoopProviderTest` 10, `WhoopMapperTest` 6; frontend tsc, build, **88 tests**, call
  surface **472** regenerated, `FrontendCallSurfaceTest` green. Seen in a `zz` harness (deleted, launch.json
  reverted) at 375 px EN light + AR dark: client data / stale / expired / revoked / API error / no data / syncing /
  not connected, coach profile available / not permitted, booking toggle. **Full `./mvnw -o -Pit clean verify`:
  539 unit + 676 IT, 0 failures.**
- **Restart the backend** (new beans + migration already applied). Owner next: review → commit + push (backend
  first); register the WHOOP app and follow `WHOOP_ACTIVATION.md` §14; native Arabic read.

**▶▶▶ NEWEST (2026-10-07) — My Runs stores runs; Strava behind a provider abstraction + mock (phase_cf).
BACKEND + FRONTEND, UNCOMMITTED.** Owner brief "Build My Runs inside Client Profile → Progress"; no Strava
API access yet. **Activation, settings, mock testing: `STRAVA_ACTIVATION.md`.** 1 specialist (Security,
targeted): F1–F4 + F6 fixed below; F5 (mock trusts athlete in code, dev only) and F7 (admin can read a
client's runs/routes and disconnect — house admin pattern) left as owner notes.
- **Reverses the old "fetched live, never stored" design** (owner rule): `runs` table, upsert ON CONFLICT
  (user, source, source_activity_id); runs survive disconnect; Strava delete = hidden-but-kept. Both are
  config (`RUNS_KEEP_AFTER_DISCONNECT`, `RUNS_KEEP_SOURCE_DELETED`, default true). **Owner decision open:**
  Strava's API Agreement ("no Strava Data in cache > 7 days", deletions within 48 h) conflicts with
  permanent storage — decide before applying for Strava production access.
- Providers: `StravaProvider` interface; `RealStravaProvider` (`STRAVA_ENABLED=true`, only class calling
  strava.com; paging, typed 401/429/5xx, 404 = gone, deauthorize on disconnect); `MockStravaProvider`
  (`STRAVA_MOCK_ENABLED=true`, on in application-local; prod refuses it). Neither → no bean, "not available",
  stored runs still readable. `RunActivityTypes` = Run/TrailRun/VirtualRun.
- **Connect flow changed (F1):** the public callback no longer completes; it redirects to
  `/client/health?status=authorized&code&state` and the signed-in app calls `POST /api/fitness/{p}/complete`,
  which requires state.user == session user, then imports. Old live `GET /{p}/activities` removed.
- Webhooks: `GET/POST /api/fitness/strava/webhook` (public; SecurityConfig + RolePolicy ANY). Stored only
  for connected athletes, de-duplicated (unique key), ≤100 pending per athlete, processed every 20 s
  (`StravaWebhookService`), settled ones purged after 30 days; content always re-read from Strava, owner
  athlete checked (F4), delete only on 404, deauthorization only on a REFUSED refresh (F2).
- **Pre-existing bug fixed:** `freshAccessToken` marked needs_reauth then threw → rolled back; now
  `noRollbackFor = ConflictException`. Refresh outage (5xx/429/timeout) no longer marks needs_reauth.
- Reads: `GET /api/fitness/runs` (paged, range week|month|30d|all), `/runs/{runId}` (OwnershipGuard
  `runId` + owner query), `/runs/stats`, `/runs/weekly`, `/runs/monthly`; `POST /api/fitness/strava/sync`.
- Frontend: Progress hub row "My Runs" → view `runs` (Segmented ranges, HeroNumber + MetricStrip, weekly/
  monthly bars, list with Show more, Strava panel, dev mock panel when `mock`) → view `run` (RouteMap on the
  existing Leaflet/OSM, metrics, details). Old CollapsibleSection at the hub's bottom removed.
- DB: `phase_cf_my_runs.sql` applied to `deeebb` + `fitlink_it`, appended to baseline (verified loads).
- Verified: full `./mvnw -o -Pit clean verify` **523 unit + 656 IT, 0 failures**; frontend tsc, build,
  **78 tests**, call surface 468 regenerated, FrontendCallSurfaceTest green. Walked in the browser
  (backend on 8081 + zz harness 5179, AR dark + EN light, 375 px): connect → import → list/detail/route →
  mock new run (webhook) → disconnect keeps runs; launch.json reverted, test session + test rows deleted.
  **Restart the backend.** New Arabic strings are Claude's. Unrelated: frontend `ios/App/App.xcodeproj/
  project.pbxproj` was already modified (Oct 6) before this session — not touched.

**▶▶ PUSHED 2026-10-06: backend `6c56c6a`, frontend `e785689`** — everything below (items 1–5 and the
dark-mode default) is committed and pushed. Full `./mvnw -o -Pit clean verify` before push: 511 unit + 634 IT,
one failure (`GymTourIT.panoramaValidation`, order-dependent on the shared recording store) fixed in the test
and re-run green. Restart the backend; phase_cd + phase_ce are already applied locally.

**▶▶ RESUME HERE (end of session 2026-10-05) — owner requests DONE and verified; committed 2026-10-06
(see above).** Details are in the four NEWEST blocks
right below (newest first); this is the map:
1. **360° tour = connected walkthrough** (frontend): no area list, arrows only, arrival heading
   (`arrivalView`). 2. **Tour publish rule** (backend+frontend): publish refused unless every area is
   reachable from the start; live edits that would cut an area off are refused (`GymTourService`,
   `GymTourIT` 14). 3. **Onboarding** (frontend): language switch beside the Welcome logo; role picture
   arrows + Arabic headlines over generated `public/img/join-roles-ar.jpg` (owner may supply a text-free
   original); **client sign-up 3 steps**. 4. **Coach sign-up 5 steps + Egyptian national ID**
   (backend+frontend, migration **phase_cd** applied to `deeebb` + `fitlink_it` + baseline; encrypted;
   admin-only reveal).
5. **Gym sign-up 4 steps + coach location follows gym affiliation** (backend+frontend, data fix
   **phase_ce** applied to `deeebb` + `fitlink_it`): see the NEWEST (latest) block. Restart the backend.

**Last verified state (2026-10-05):** backend full `./mvnw -o -Pit verify` **511 unit + 627 IT, 0 failures**
(after all four). Frontend `tsc`, `vite build`, **73 tests**, call surface **462** (regenerated,
`frontend-call-surface.json` modified), `FrontendCallSurfaceTest` green. Backend restarted by the owner
after phase_cd. Graphs rebuilt + merged. Harness files deleted; `.claude/launch.json` unchanged.

**Next steps:** (a) owner review → commit + push, **backend first**, as abdelrahman-eldeeb — backend:
GymTourService/GymAreaLinkRepository/GymTourIT, national-ID files (EgyptianNationalId + test,
CoachNationalIdIT, phase_cd, baseline, CoachProfile, UserDtos, AuthServiceImpl, admin approval
controller/service/DTO, LocationDiscoveryIT, call surface json), HANDOFF; frontend: all 23 changed paths
(incl. new SignupSteps.tsx, signupRules.ts, specialtyLabel.ts, join-roles-ar.jpg; TourAreaStrip.tsx
deleted). (b) Owner questions: one national ID on two coach accounts allowed? ask existing coaches for
their ID? block-publish already decided (done). (c) Native Arabic read of the new strings (all Claude's).

**Gotchas from this session:** ports 5175/5176 are taken by OTHER projects (`~/Manga`, `~/Desktop/tabeeby`)
— for a `zz` harness add a temporary `frontend-harness` config on **5179** and revert launch.json after.
Vite's watcher still misses edits: restart the preview before trusting it. Browser screenshots can lag
state — confirm with javascript_tool. PIL has no real inpainting here (no cv2/numpy); the Arabic role
art was made by column interpolation (`join-roles-ar.jpg`). `TokenCipher`'s key now guards
unrecoverable data (national IDs): back it up, rotate only by re-encrypting.


**▶▶▶▶▶▶▶▶▶ NEWEST (2026-10-06) — dark mode is the default. FRONTEND ONLY, UNCOMMITTED.** No saved
`fitlink-theme` → dark (`ThemeContext.initialTheme` and the index.html first-paint script). The profile switch
(client/coach/gym, `ThemeToggle`) is now **Light Mode** (Sun icon, on = light; EN "Light Mode" / AR "الوضع
النهاري"). A saved choice is kept. Verified in the browser: fresh visit → dark, saved light → light; tsc, 73
tests. Admin has no switch, so admin now opens dark too.

**▶▶▶▶▶▶▶▶ NEWEST (2026-10-05, latest) — gym sign-up in 4 steps + coach location follows gym affiliation
(phase_ce). BACKEND + FRONTEND, UNCOMMITTED.** 0 specialists (tightening change; no new access granted).
- **Gym sign-up** (`RegisterGym.tsx`, shared `SignupSteps`): 1 phone + password · 2 manager name, email, DOB,
  gender · 3 gym name, registration number, address (building, street, area, city, governorate, Maps link) ·
  4 map pin (still optional) → Submit. Per-step checks (Egyptian mobile, strong password, reg-number pattern);
  a server refusal sends the manager back to its step. Strings `auth.register.gym.step1..4`; unused
  `managerDetails/businessDetails/accountSecurity` removed.
- **Server gym checks (new, mirror the form):** `GymServiceImpl.validateGymDetails` — name required, reg number
  `^[A-Za-z0-9/-]{3,30}$` (stored trimmed), duplicate → 409 (backs `uq_gyms_registration_number`), address
  parts required. `GymSignupDetailsIT` (2).
- **Coach step 5 follows step 3** (`RegisterCoach.tsx`): no gym → own pin, optional · FitLink gym → no pin;
  the gym's pin shown on a read-only `PinMap` (new `readOnly` prop), or "not on the map yet" if the gym has
  none · gym not on FitLink → pin REQUIRED (`SignupPinField required`), coach is independent. Picking a
  FitLink gym, switching Yes/No or search/"not listed" clears any pin. Removed `location.signupCoachAtGym`.
- **Backend (`AuthServiceImpl.registerCoach`):** gym resolved BEFORE any write and only if
  `Discoverability.listed` (pending/rejected/suspended → 404); stored `is_independent = (no FitLink gym)` —
  the meaning hiring/removal already used; pin + FitLink gym → 400; "yes" + external name + no pin → 400.
  Location stays DERIVED (`ProviderLocations.of`): the coach row holds no copy, so a gym moving its pin
  moves its coaches. `GymDirectoryEntry` + `latitude/longitude` (public, approved gyms only).
  `CoachSignupLocationIT` (5).
- **phase_ce** (data only): `is_independent = true` where `affiliated_gym_id IS NULL` — applied to `deeebb`
  (1 row) and `fitlink_it` (0). Baseline unchanged (schema-only).
- Verified: `./mvnw -o -Pit verify` targeted — 511 unit + 23 IT (CoachSignupLocation, GymSignupDetails,
  CoachNationalId, RegistrationGender, LocationDiscovery) green; full IT suite NOT re-run. Frontend tsc,
  build, 73 tests, call surface 462 regenerated, `FrontendCallSurfaceTest` green. Arabic/RTL walked at 375 px
  in a `zz-signup` harness (stubbed directory; deleted, launch.json reverted): gym 1→4 + Back keeps values;
  coach states A/B/C, gym A→B, Yes→No, payloads checked. **Backend restart needed** (directory pin).
- **Open (owner):** gym pin is still optional, so a FitLink-gym coach has no map spot until the gym sets
  one — make it required? A coach's sign-up claim of a FitLink gym is taken without the gym's consent and
  links them at once (pricing, payee, roster access) — pre-existing, not changed; should the gym confirm?
  New Arabic strings are Claude's.

**▶▶▶▶▶▶▶ NEWEST (2026-10-05, later) — coach sign-up in 5 steps + Egyptian national ID (phase_cd).
BACKEND + FRONTEND, UNCOMMITTED.** 1 specialist (Security, targeted, read-only): no CRITICAL/HIGH/MEDIUM.
- **Steps** (`RegisterCoach.tsx`, shared `components/SignupSteps.tsx` + `lib/signupRules.ts`, client sign-up
  now uses them too): 1 phone + password · 2 name, email, **national ID**, **date of birth** (server requires,
  16+), gender · 3 certificate (required) + nutrition cert (optional) + **training history** (required —
  experience years derive from it) + bio + gym affiliation · 4 specialties (≥1) · 5 map pin (optional) +
  **city** + **offers online** → "Submit for approval" = the same single registerCoach call. Fields the brief
  did not place were placed by meaning (bold). Per-step Next gating + checks; server refusal → the step it is
  about (`stepOfError`); Files kept as File objects across steps. Specialty chips via `specialtyLabel`.
- **Experience description:** removed from the sign-up only (frontend state, payload, `RegisterCoachRequest`
  TS type). Still used by coach Profile (edit), admin Coaches, client/gym CoachDetail, so the column and the
  Java DTO component stay (older app builds may still send it).
- **National ID (new, real field):** `coach_profiles.national_id_encrypted` VARCHAR(255) (`phase_cd_coach_national_id.sql`,
  applied to `deeebb` and `fitlink_it`, added to `baseline_2026_10_02.sql`). `RegisterCoachRequest.nationalId`
  (last component) required; `EgyptianNationalId` folds Arabic-Indic/Persian digits, spaces, dashes, then
  `^[0-9]{14}$` (no structure decoding, per brief). Stored **only** as `TokenCipher` AES-GCM ciphertext. In no
  response — read back only by admin: `GET /api/admin/coaches/{id}/national-id` (no-store, each reveal logged
  without the number) → admin Coaches card "National ID · Show". Old coaches: null ("Not given"). No unique
  constraint (owner question: may one person hold two coach accounts? would need a keyed hash to enforce).
  Profile cannot edit it (not asked).
- **Security notes (LOW, not fixed):** (1) TokenCipher has no AAD, so with DB *write* access an OAuth-token
  ciphertext could be swapped into the column and shown on the admin screen — optional purpose-AAD later;
  (2) **`fitlink.crypto.token-key` now protects unrecoverable data** (national IDs, unlike re-connectable OAuth
  tokens): back it up with the DB; rotate only by re-encrypting, never by replacing the key.
- **Pre-existing bug fixed:** TrainingHistoryEditor's "Add a place" `Button` had no `type`, so it submitted
  the surrounding form (stray error banner before; would have skipped a step now) → `type="button"`.
- Tests: `it/CoachNationalIdIT` (4: required/validated with no echo, Arabic digits folded + ciphertext only,
  absent from pending list/profile, admin-only reveal + no-store + 404 + null for old coaches),
  `EgyptianNationalIdTest` (2), `LocationDiscoveryIT` signup helper sends nationalId. **Full `-Pit verify`:
  511 unit + 627 IT, 0 failures.** Frontend tsc, build, 73 tests; call surface 462 (+admin reveal),
  `FrontendCallSurfaceTest` green. Walked EN + AR in a `zz` harness (deleted): 5 steps, validation, back keeps
  everything incl. the file, refusal → step 2, final payload complete (nationalId ASCII, no
  experienceDescription), lands on /coach/home.

**▶▶▶▶▶▶ NEWEST (2026-10-05) — onboarding language switch, role-picture arrows + Arabic, client sign-up in
3 steps. FRONTEND ONLY, UNCOMMITTED.** 0 specialists (no API/auth/data change; call surface unchanged, 461).
- **Welcome:** `WelcomeLanguageSwitch` beside the logo (Languages icon + the other language in its own script,
  `settings.language.option.*`), same `useLanguage().setLanguage` → i18next cache `fitlink-lang` as Profile's
  LanguageToggle. No second language system.
- **Role picture:** the English headlines are baked into `/img/join-roles.jpg`. Arabic uses
  `/img/join-roles-ar.jpg` (generated: each headline box rebuilt column by column from the photo above/below
  it, softened, ×0.8, feathered — PIL only; a designer's text-free original should replace it file for file)
  and `RoleArtOverlay` draws `welcome.roleArt.{role}.lead/accent` as SVG text in picture pixels.
  `JoinArt` picks the file by language (`joinArtSrc`; also SignupScene's background and the wipe slices).
  Every panel has a small arrow (lucide ArrowRight bottom-right / ArrowLeft bottom-left in RTL, 40 px in
  picture pixels, positions in `JOIN_PANELS[].arrow`), no "click here" text; overlay fades during the wipe and
  the zoom. Panels were already whole-polygon links.
- **Client sign-up = 3 steps** in `RegisterClient.tsx`: 1 phone + password, 2 name + email + **date of birth**
  + gender, 3 fitness goals → the same single `registerClient` call. **DOB kept** (step 2): server requires it
  (`RegistrationValidator`: not null, not future, 16+) and health metrics compute age from it. Steps are
  history entries on the same path (`state.step`) — header/phone Back step back without losing input;
  `useUnsavedChangesGuard(dirty, { samePathFree: true })` (new opt-in; default unchanged so coach Profile's
  sub-view prompts still fire). Step 1 checks the server's phone/password regexes before Next. A server
  refusal goes back to the step it is about (`stepOfError`, by message: phone/password → 1;
  email/birth/16/gender → 2). A refresh on a later step with empty answers shows the first incomplete step.
  Progress = 3 segments (`bg-brand-fill` / `bg-ink-300`) + "Step n of 3". Goals labels via new
  `lib/specialtyLabel.ts` + `specialty.*` keys (12 seeded names; admin-added ones show their DB name).
  Google sign-up: step 1 is phone only, email read-only on step 2 (as before).
- **Coach and gym sign-up NOT split** — separate, much longer forms (training history, certificates, gym
  details) with no fitness goals; the brief's 3 pages describe the client form.
- Verified in a `zz` harness at 375×812 (+ 375×667): EN→AR switch persists and flips RTL; Arabic role
  picture; English arrows; step 1 validation (AR); Back keeps values, no prompt; step 3 Arabic goals;
  phone-taken refusal jumps to step 1; success payload identical in shape, lands on /client/home in Arabic.
  tsc, build, 73 tests. Strings EN+AR (Arabic by Claude). Server error texts stay English (as before).

**▶▶▶▶▶ NEWEST (2026-10-04, later) — 360° tour = connected walkthrough, frontend only, UNCOMMITTED.**
Owner brief "360° Connected Walkthrough Redesign". 0 specialists (no API/auth/data change). Audit found
phase_cb (§0.000000000000000000) already had the graph model the brief asks for: `gym_areas` = nodes,
`gym_area_links` = directed arrows at yaw/pitch (one-way allowed, unique from→to), `gym_tours.start_area_id`,
admin tap-to-place / move / retarget / delete arrows, "also add the way back" (yaw + π), Preview, in-viewer
transitions, preload of linked scenes only, one viewer per tour. **Gap closed:** (1) the `TourAreaStrip`
area picker (a persistent panorama list under the viewer) is **deleted** from client/coach `GymTour`, gym
`Tour` and admin Preview — visitors move only by arrow; (2) client/coach tour page is full-height
(`h-full flex` page, viewer `flex-1`, edge-to-edge), Back = exit; (3) **arrival heading:** `lib/tour.ts
arrivalView(tour, from, to)` = face away from the destination's arrow back to where you came from (back.yaw
+ π, pitch 0), fed to PSV via `transitionOptions` as a function (link moves only); a one-way arrow keeps
the walked heading as before; (4) admin warnings reworded: an area no arrow reaches from the start is
**unreachable for visitors** (shown in the tour card and in Preview) — not a server rule, publish still
allowed. Strings: `client.gymTour.helpJump` / `areas` removed, `helpWalk` reworded (EN+AR, Arabic by
Claude). Tests: `tests/tour` +4 (73 total). Verified: tsc, build, tests; walked in a `zz` harness at
375 px (Entrance → Reception faced away from the Entrance door; Reception → Free Weights with a back arrow
at yaw 1 arrived at ≈237°); harness deleted. **Local data:** gym 7 has a PUBLISHED tour, 2 areas, **0
arrows** — its 2nd area is now unreachable until the admin adds an arrow (no connections were invented).
Writes stay admin-only (phase_cb owner rule: "curated by FitLink") although the brief says "admin/gym".
**Follow-up (owner, 2026-10-05): "make tour blockable if areas don't follow each other" — BACKEND + frontend,
UNCOMMITTED.** `GymTourService.publish` refuses (409, names the areas) unless every area is walkable from the
start area by arrows (BFS, `reachable`; one-way arrows count). **Live tours:** delete arrow, retarget arrow,
change start, delete area are refused (409, nothing changed, R2 untouched — checked before any discard) when
they would cut visitors off from an area they can reach now (`requireNoneCutOff`; drafts are free; areas
already unreachable — a new area added to a live tour, or a tour published before this rule — block
nothing). Edges come from new scalar query `GymAreaLinkRepository.findEdgesByGymId` — loading arrow
entities before `deleteArea` caused a TransientObjectException (DB cascades the arrows). Admin: Publish
disabled while an area is unreachable, warning says why. `GymTourIT` 14 (new `connectedRule`;
`publishRules` now links its two areas). Full `-Pit verify` not re-run. Owner's local gym 7 tour:
Corridor ↔ Entrance, connected.

**▶▶▶▶ NEWEST (2026-10-04) — PREMIUM REDESIGN R1–R10 + "not vibecoded" pass — COMMITTED AND PUSHED (both repos, backend first). Full `./mvnw -o -Pit verify` before push: 1131 tests (509 unit + 622 IT), 0 failures, 2 skipped; frontend tsc, build, tests green.**
Owner brief: presentation-only redesign drawing on NTC (editorial), WHOOP (numbers),
Ladder (coach), Hevy (sets), Strava (stat strips), ClickCoach (discovery/booking).
2 specialists: marketing gap (six-reference research) → UI/UX (triaged it: 22
accepted / 13 adapted / 8 rejected; plan + per-batch progress log in
`UI_REDESIGN_PLAN.md`, built R1–R10). Owner answers: Next-session card WITH coach
photo (backend below), success GREEN (`--color-success` #15803D / #4ADE80, only
for done states, always labelled), all four layout changes approved (client Home,
client coach profile, client Profile, Explore), stock photos for now, coach `bio`
= About. **Backend:** `BookingResponse` + `coachPhotoUrl` (R2 file URL only, never
the inline data URL) + `coachSpecialtyNames` (sorted); `BookingServiceImpl`
injects `FileStorageService`; `it/BookingCoachFaceIT` (2 tests) + Lifecycle /
External / Price ITs green (41). Frontend type on `Booking` in types/index.ts.
**Frontend:** 155 files; new `BookingSummary.tsx`, `SetTable.tsx`; kit pieces
SectionHeader / MetricStrip / HeroNumber / ActivityRow / PhotoHero in CoachUI.tsx;
type-scale classes `text-display/h1/h2/h3/body/caption/overline/num-xl/l/m`;
`fl-confirm` check animation; `design-system/fitlink/MASTER.md` rewritten.
Orchestrator re-verified: tsc, build, 69 tests, call-surface unchanged, diff has
no logic lines besides badge colour mapping and the Next-session card. Flagged
(needs backend, NOT built): week streak, goal %, progress by category, activity
feed, live set logger / rest timer, previous values / exercise history, session
count on coach profile, token weekly delta, achievements. Kit-level only (not
redesigned): coach Templates editor, ClientDetail charts, Diet/Grocery, Wallet
hub, Bundles, MyMemberships, MyPasses, gym Classes capacity bar, gym roster
cards. Pre-existing, not fixed: BannerCard raw hex; Packages photo card message
button overlaps a long Arabic title; hard-coded English ("Looking up price…",
min-notice line). Not seen signed in with real data (zz harness only). Full
`./mvnw -o -Pit verify` re-run 2026-10-04: green (see header).

**▶▶▶ (2026-10-03, later) — "not vibecoded" UI pass, frontend UNCOMMITTED
(136 files, +758/−705), backend only adds `UI_VIBECODE_AUDIT.md` (untracked).**
Owner asked to remove a viral list of 20 "vibecoded app" tells without touching
logic. 2 specialists (UI/UX with ui-ux-pro-max + design-review; marketing gap on
Strava/Careem/Airbnb/WHOOP). Owner chose: **IBM Plex Sans + IBM Plex Sans Arabic**
(Inter fully removed), client Home "What are you looking for?" trio → divider
rows, missing ink-200/400/600 shades fixed everywhere (248 uses, 94 files), admin
copy untouched. Also: Welcome gradients → flat `--color-hero-panel`; photo chips
solid scrim (glass BottomNav kept, owner rule); coloured side stripes / tinted
boxes with matching borders removed; dark tint-1 `#0B3B3F`, `--color-border`
default, dark card hairline ring, nav idle icon token; `LucideProvider
strokeWidth 1.75` in main.tsx + soft-filled active nav icon; emoji → icons; radius
tokens input/card/panel/sheet; `rtl:tracking-normal` ×27; `tabular-nums` on
prices; em dashes 0 in both locales (placeholders → "–"); 15 copy rewrites EN+AR.
Verified (orchestrator re-ran): tsc, build, 69 tests, call-surface snapshot
unchanged, diff has no logic lines. Visual pass by the agent at 375 px EN light +
AR dark (Welcome, client Home, Explore, coach/gym Home). Details and per-criterion
status: `UI_VIBECODE_AUDIT.md` §0. Left: Explore filter sections pass an unused
`icon` prop; "Train on your terms." hero copy unchanged; hard-coded English in
RescheduleWidget / useGymClassPrompt / usePostSessionPrompt / lib/tour.ts (needs
t() calls). New Arabic copy is Claude's. **Owner follow-up:** Welcome slide
headlines (`welcome.slide.*`, EN+AR) reverted to the originals — never rewrite
them; Welcome slideshow fix: a slide that wraps round the loop (slide 1 as
slide 4 comes in) no longer sweeps across the screen — only slides adjacent
before and after the change glide (`loopOffset` + `shownIndex` in Welcome.tsx).
Next: owner review, then commit + push.

**▶▶ RESUME HERE (end of session 2026-10-03) — all owner requests of this
session are DONE, verified, COMMITTED and PUSHED:** backend `0f9463f`
(branch `backend`, the online-sessions rule + call surface + this file) and
frontend `4fea5d5` (branch `frontend`, everything since `2b6fe6a`: batches
1–5 of 2026-10-02, the coach follow-ups, the gym redesign and this session's
gym reorganisation). Both working trees clean. Backend code changed →
restart the IntelliJ backend. Postgres "fitlink" on 5434 must be started by
hand. Next: wait for the owner's next request.

**Last verified state:** backend full `./mvnw -o -Pit verify` 1129 tests, 0
failures (after the online-sessions rule; no backend change since). Frontend
`tsc`, `vite build`, 69 tests, call surface regenerated (461 triples),
`FrontendCallSurfaceTest` green. Graphs rebuilt + merged at session end.
Nothing seen signed in with real data — only `zz-gym` harnesses (deleted).

**Gym screens as they stand now** (the DONE blocks below are the history;
where they disagree, this list wins):
- **Coaches** tabs **My coaches · Manage · Hiring**. My coaches = `StatTile`s
  (Coaches · Need a coach) + roster; each card: Manage sessions (pushes
  `?tab=sessions` + `{coach, view}` → `GymSessions` per-coach panel, Back →
  roster) · Bookings · **Manage packages** (`/gym/packages` with the coach);
  ⋯ = Remove only. **Manage** = Coach assignments (`/gym/pending-assignments`:
  Auto/Manual setting + packages/sessions waiting for a coach) · Coach Session
  Payout (`/gym/payout`, `Payout.tsx`) · Individual Session Pricing
  (`/gym/pricing`, `IndividualPricing.tsx`). No Sessions tab; `/gym/sessions`
  → `/gym/coaches`.
- **Profile** = cover with initial avatar; the name line › opens Edit details
  (form + "Location on the map" card under Save) · 360° tour · My Credit ·
  Language · Dark mode · Sign out. Views: credit / details / location.
- **Members** = StatTiles (Active members · Tiers on sale, tap = tab) + tabs
  with small icons (Members/Users, Tiers/Layers).
- **Classes** = StatTiles (Upcoming · Places booked) + Upcoming/Completed as
  the client/coach pill buttons ("(n)" counts, `bookings.tab.*` labels).
- **Home** Attendance = class attendance only; **Attendance page** = Class
  attendance · Most popular classes · Retention.
- **Sessions (gym, per coach)**: in-person-only hours editor; ONLINE slots
  read-only "Online · set by the coach".
- Kit additions this session: `NavRow tile`, `StatTile`, `StatusTabs` option
  `icon`.

**Gotchas found this session:** Vite's file watcher does not see edits on
this machine — restart the dev server before trusting what it shows
(`frontend-verify` on 5175 works with a `zz-*` harness; another chat may hold
5174). Rewriting locale JSON with `json.dump(indent=2, ensure_ascii=False)`
keeps the files' format. `npm run call-surface` regenerates the backend
snapshot whenever API calls move between screens.

**Open / not done:** Arabic strings added this session are Claude's (native
read wanted); no Security specialist review of the online-sessions rule (it
only narrows gym permissions; IT-covered); no signed-in check of any gym
screen; the old items listed in the 2026-10-02 block below still stand
(Health Connect needs an Android app, Arabic `InfoPlist.strings`, real-iPhone
HealthKit test, WHOOP paused).

**DONE — owner rule "a gym must not generate a coach's online sessions; online
is entirely up to the coach".** 0 specialists.
- Server: `auth/web/GymActing.java` (new: `isGymManager()` + refusal text
  `ONLINE_IS_COACHS`); `AccessLinkRepository.availabilitySlotOwnedBy` /
  `coachPackageOwnedBy` no longer give a gym an affiliated coach's ONLINE slot
  or package (PATCH/DELETE slot, deactivate/reactivate/delete package → 404);
  `AvailabilityServiceImpl.createSlot` and `CoachPackageServiceImpl.create`
  refuse a gym caller ONLINE (409, behind RoleGuard's 403); gym-placed packages
  were already forced IN_PERSON (`createForGymCoach`).
  `WorkingHoursService.setWorkingHours` + `WorkingHoursRepository.deleteByCoachIdAndMode`:
  **each side replaces only its own half of an affiliated coach's week** — a
  gym sends IN_PERSON only (ONLINE → 409), an affiliated coach ONLINE only
  (IN_PERSON → 409 "Your gym sets your in-person hours…", admin exempt; this
  also fixes the old bug where the coach's online save wiped the gym's
  in-person week). Response = the whole stored week. Slot generation only
  adds, so a half-week save never removes the other side's slots.
- `it/GymOnlineSessionsIT.java` — 4 tests over HTTP, incl.
  `eachSideSavesItsOwnHalf`. **Full `./mvnw -o -Pit verify`: 1129 tests, 0
  failures, 2 skipped.**
- Frontend: `WorkingHoursEditor` has `inPersonOnly` (mirror of `onlineOnly`;
  gym `Sessions.tsx` passes it — no In-person/Online switch for the gym). Gym
  slot rows: ONLINE slots read-only (no − n +, no Remove), line
  `gym.sessions.onlineByCoach` "Online · set by the coach".
- Not done: no Security specialist review (the change only narrows gym
  permissions and is covered by the IT, incl. an earlier mutation check).

**DONE — gym Profile redesign** (HISTORY — later reshaped, see the list above; owner drafts, 0 specialists, frontend only,
no API change). `src/pages/gym/Profile.tsx` is now the coach-Profile pattern:
hub + sub-screens as history entries (`state.view`: credit / details /
location / assignment / pricing / payout), `TopHeader` Back with fallback
`/gym/profile`, nav hidden on sub-views (GymLayout already did that). Hub =
cover header (Add/Change cover, name, Managed by, status badge) · **Manage**
(Coach packages, Random assignments, 360° tour — links) · **Account** (My
Credit with balance, Edit details, Location on the map with "Not set") ·
**Coaches & pricing** (Coach Assignment showing Auto-assign/Manual, Individual
Session Pricing showing the stored price, Coach Session Payout with "Split set
for n of m coaches") · **App** (Language, Dark mode bare toggles) · Sign out.
Assignment is a radiogroup that saves on tap; pricing and payout use large
amount fields; the split example uses the **saved** price (it used the typed
one). Leaving a sub-screen resets its form (details / price / payout picker).
`SetupLink`, `CollapsibleSection`, `Card` no longer used here. New strings
`gym.profile.editDetailsHint / coachesGroup / pricePerSession / payoutSetFor`
(Arabic by Claude). Checked at 375 px light EN + dark AR in a `zz-gym`
harness (deleted): hub, payout example, gym slot list with an online slot,
in-person-only hours editor. `tsc`, `vite build`, 69 tests,
`FrontendCallSurfaceTest` green. Not seen signed in with real data.

**DONE (same session, owner follow-up on the gym drafts, 0 specialists, frontend only):**
- **Attendance:** gym Home's Attendance section shows **class attendance only**
  (% + "18 of 24 places attended"); retention was moved onto the Attendance
  page, which is now three sections — Class attendance (turnout), Most
  popular classes, **Retention** (renewed of ended + new footnote
  `gym.attendance.retentionFootnote` "60% retention").
- **Gym Profile, second pass:** the cover shows the gym's initial in a white
  avatar (the cover placeholder's own initial is suppressed with an empty
  `fallbackIcon`), and the **name line with › opens Edit details** — like the
  coach / client profiles. Edit details carries "Location on the map" as a card
  row under its Save (the Edit details and Location rows left the hub). Hub rows
  are now **cards with tinted icon tiles** as in the drafts: a Manage card
  (Coach packages, Random assignments, 360° tour — `Rotate3d` icon), then single
  cards for My Credit, Coach Assignment, Individual Session Pricing (`Coins`),
  Coach Session Payout (`ArrowLeftRight`), and the card versions of Language /
  Dark mode. `NavRow` got an optional `tile` prop (coach screens unchanged).
  Strings `gym.profile.editDetailsHint` / `coachesGroup` were removed again.
- Checked at 375 px (EN light, AR dark) in a `zz-gym` harness, deleted.
  **Vite's file watcher does not see edits on this machine** — a running dev
  server (incl. another chat's on 5174) keeps serving old modules; restart it
  (`frontend-verify` on 5175 works with the harness) before checking a change.

**DONE (same session, fourth owner request — supersedes parts of the third
below; 0 specialists, frontend only, no API change):**
- **Coaches tabs = My coaches · Manage · Hiring** (owner reordered, same day).
  Card button label is "Manage packages"; gym Classes' pills and the Upcoming
  tile use `bookings.tab.upcoming / completed` ("Upcoming" / "Completed");
  `gym.classes.upcoming / completed` keys removed. The Sessions tab is gone:
  "Manage sessions" on a roster card pushes `?tab=sessions` with
  `{ coach, view: 'sessions' }` and `GymCoaches` renders `GymSessions` (now
  just the per-coach panel with its own TopHeader, Back → roster; the coach
  picker was deleted). `/gym/sessions` redirects to `/gym/coaches`.
- **Packages** is a third action on each roster card (beside Manage sessions /
  Bookings; the row wraps at 375 px); the ⋯ sheet lost "Generate package".
- **Manage tab:** Coach assignments · **Coach Session Payout (moved off the
  gym Profile to new page `/gym/payout`, `pages/gym/Payout.tsx`)** ·
  Individual Session Pricing. `parentOf`: pending-assignments / pricing /
  payout → `/gym/coaches?tab=manage`; packages → `/gym/coaches`. Profile now:
  identity · 360° tour · My Credit · Language · Dark mode · Sign out.
- Members: `StatusTabs` options take an optional `icon` — Members (Users) and
  Tiers (Layers). Gym Classes: Upcoming / Completed are the client/coach pill
  buttons with "(n)" counts instead of underline tabs.
- Strings: `gym.coaches.tab.manage`, `gym.myCoaches.packages`, coaches
  subtitle reworded; removed `gym.coaches.tab.sessions`,
  `gym.myCoaches.generatePackage`, `gym.sessions.pickCoach / subtitle`.
  Call surface regenerated (461), `FrontendCallSurfaceTest`, tsc, build, 69
  tests green; checked at 375 px EN light + AR dark (harness deleted).

**DONE (same session, third owner request — HISTORY, superseded by the fourth; 0 specialists, frontend only, no API change):**
- **Coach setup moved from gym Profile to Coaches** (My coaches tab): two
  `StatTile`s (Coaches · Need a coach = pending package + session
  assignments), then a Manage card — Coach packages (`/gym/packages`), **Coach
  assignments** (`/gym/pending-assignments`, value Auto-assign/Manual, hint "n
  waiting"), Individual Session Pricing (new page `/gym/pricing`,
  `pages/gym/IndividualPricing.tsx`, which also exports
  `isIndividualSessionType`). `parentOf`: packages / pending-assignments /
  pricing → `/gym/coaches`; tour / penalty-pay → `/gym/profile`.
- **Coach assignments = the old Random assignments page + the Auto-assign /
  Manual setting** at the top (saves on tap via `updateGym` with the stored
  details; title renamed `gym.assignments.title`, EN "Coach assignments").
- **gym Profile** now: cover/identity · 360° tour · My Credit · Coach Session
  Payout (kept here; its worked example reads the saved price) · Language ·
  Dark mode · Sign out. Views left: credit / details / location / payout.
- **Draft icon tiles:** new kit `StatTile` (icon on a tinted square, teal or
  amber, value + label). Members: Active members · Tiers on sale (tap = tab);
  Classes: Upcoming · Places booked; Coaches as above. New strings under
  `gym.coachSetup.*`, `gym.assignments.howTitle / waitingTitle` (Arabic by
  Claude). Call surface regenerated (`npm run call-surface`, still 461
  triples) and `FrontendCallSurfaceTest` green; `tsc`, build, 69 tests green.
  Checked at 375 px EN light + AR dark in a `zz-gym` harness (deleted).

**Other uncommitted work of 2026-10-03, done and verified (frontend unless noted):**
- **Gym UI redesign** (Home, Coaches/Sessions/Hiring, Browse coaches, Classes,
  Memberships) — details in the bullet "Gym UI redesign (2026-10-03…" in the
  fifth-batch block below. The owner's gym drafts reused coach screens; a
  UI/UX + market-gap assessment (2 agents) said take only the design language.
- **Certificate viewer** is an in-app screen with history-based Back; PDFs in
  the iOS app are drawn with pdf.js (new dep `pdfjs-dist@4.10.38`) via
  `CapacitorHttp` — untested with a real signed R2 URL in the app.
- **Coach Profile** slimmed (Messages moved to the Clients header; Edit
  Profile row removed; Professional-profile rows live at the bottom of Edit
  Profile); **coach and gym navs = the client's glass bar, tab roots only.**
- Harness recipe for signed-in screens without a password: `zz-*.html/.tsx` in
  the frontend root that seeds `fitlink_session_token/user/pid` +
  `fitlink_auth_purged_v1`, stubs `window.fetch` by path, `history.replaceState`
  to the route, then `import('./src/main')`. Roles: CLIENT / COACH /
  GYM_MANAGER. Theme key `fitlink-theme`, language key `fitlink-lang`. Delete
  the harness after.

**UNCOMMITTED (2026-10-02), fifth batch — coach Profile / Hiring / utility
screens redesign from an owner draft** (frontend only, 0 specialists; no API,
validation or business-logic change; `FrontendCallSurfaceTest` green):
- **Coach Profile** is now a hub + sub-screens as history entries
  (`state.view`: credit / edit / location / specialties / certs / portfolio),
  replacing nine CollapsibleSections. Hub = identity (photo button, name, city,
  status) and grouped `NavRow`s: Communication · Coaching tools · Account &
  profile · Presence (job offers is an inline Switch — it saved on tap anyway) ·
  Preferences (`LanguageToggle bare` / `ThemeToggle bare`, new prop).
  Returning to the hub resets the basics + specialty forms to the saved
  profile (the unsaved guard has already asked) — otherwise the guard kept
  firing on every later tap. `?section=certifications&certKind=NUTRITION`
  (Diet/Grocery locked screens) is replaced in place by the certs view.
- **Hiring:** underline `StatusTabs`; tab now read from the URL every render
  (fixes the Invitations empty-state "Browse open positions" link doing
  nothing); specialty search bar (invisible native select over it), Filters
  chip with count, city chip, round Search; Filters is a `Sheet` (specialty /
  city / rating, Apply = old Search, Reset clears). Results and invitations are
  divided rows. **`client.explore.refine` was a missing key** (raw key showed in
  coach JobBoard, coach BrowseClients and gym BrowseCoaches) — added back as
  "Filters" / "تصفية". Hard-coded "filled" and "View gym profile →" localised.
- **Messages inbox** (shared client + coach): divided rows with initials.
- **Workout templates:** numbered compact exercise rows, trash icons, divided list.
- **Diet / Grocery locked:** shared `LockedState` (lock mark, text, button).
- **Sheet z-index 50 → 60:** sheets (also batch 4's Availability/Packages ones)
  rendered under the docked coach nav.
- New kit pieces in `CoachUI.tsx`: `SectionLabel` (no letter-spacing in RTL),
  `NavRow`, `LockedState`. New strings under `coachUi.*`, `coach.jobBoard.*`,
  `coach.templates.*`, `coach.invitations.viewGym` (Arabic by Claude).
- **Follow-up (same day), coach Profile pages from a second owner draft:** hub
  gets a subtitle, compact identity line (camera badge on the avatar; the
  name line opens Edit Profile), sentence-case groups Communication · Coaching
  tools · Account · Professional profile (Location, **Gym Job Offers is a
  sub-screen again** with the original Open/Blocked choice, Specialties,
  Certifications, Portfolio — title-only rows) · App. **Specialties = two-column
  tiles with an icon per name** (`SpecialtyIcon` in Profile.tsx keyed on the 12
  DB names, `Target` fallback for admin-added ones, inline `RacketIcon` for
  Padel; shown in the draft's order, unknown names last). Certifications and
  Portfolio follow the draft (styled `FilePick` keeps the real input + refs;
  file name is display-only state). Owner's text said "accordions" but the
  draft shows sub-screens with Back — the draft was followed.
- **Gym UI redesign (2026-10-03, owner draft + brief, 0 specialists for the build;
  a UI/UX + marketing-gap assessment ran first and found 9 of the 10 draft
  screens were coach screens with gym navs, so only the design language was
  taken).** Frontend only, no API change (`FrontendCallSurfaceTest` green):
  gym Home (identity line → profile, filled Scan QR, Today strip = classes
  today / active members / DAY revenue — all real data, revenue total + donut
  with the 4-part breakdown in a sheet, attendance inline stats + top class,
  classes agenda, memberships inline stats + tier rows; no "vs last month");
  Coaches (underline tabs, Browse in header; roster rows, ⋯ sheet = Generate
  package / Remove with a ConfirmModal); Sessions (picker rows, weekly hours as
  a disclosure row, slot rows with − n +); Hiring (post form as a disclosure
  row with Stepper, position rows, Close via ⋯); Browse coaches (search +
  filter sheet, rows); Classes (schedule form as a disclosure row, Upcoming /
  Completed tabs, agenda rows, inline coach picker, ⋯ = capacity / external /
  deactivate); Memberships (`?tab=tiers`, `&new=1` opens the form; member rows
  with expiring dot; tier rows with ⋯ = deactivate/reactivate/delete; also
  lost a wrong Back button — it is a tab root). Gym nav shows only on tab
  roots, like client/coach. Kit: `TodayStat`, `PeriodSelect`, `compact` moved
  from coach Home into `CoachUI.tsx`; `--donut-4` neutral added. Not touched:
  gym Profile, Packages, Revenue, Attendance, CoachDetail, ClientDetail.
  Checked at 375 px light/dark/Arabic in a `zz-gym` harness (deleted).
- **Coach nav = client nav (owner, later same day):** `CoachLayout` uses the
  glass `BottomNav` (lens, swipe across tabs) instead of `variant="docked"`,
  and like `ClientLayout` shows it only on the six tab roots; a sub-view in
  `location.state.view` (Profile → My Credit, Slots → hours) hides it too.
  The docked variant is now unused.
- **Profile slimmed (owner, later same day):** the hub is identity line (opens
  Edit Profile) · Coaching tools · Account (My Credit only) · App. The Edit
  Profile row is gone (the identity line already opens it). **Messages moved to
  the Clients tab** (round icon button beside Browse; `parentOf('/coach/messages')`
  → `/coach/clients`). **Location, Gym Job Offers, Specialties, Certifications,
  Portfolio are a "Professional profile" group at the bottom of Edit Profile**,
  below its Save; each still saves on its own sub-screen, and Back from one
  returns to Edit Profile. Form reset is now per form (basics when leaving
  `edit`, specialties when leaving `specialties`) — checked: dirty city →
  Specialties prompts → Leave → city back to saved.
- **Certificate viewer (`CertModal`, used by coach Profile, client and gym
  CoachDetail) is an in-app screen:** clear of the notch (safe-area top), above
  the nav (z-60), app-style round Back. Opening pushes a history entry (current
  location + `state.certViewer`, existing state such as `view: 'certs'` kept),
  so header Back, phone Back and iOS edge swipe all close it and land on the
  screen it was opened from (checked). **In the iOS app a PDF is drawn with
  pdf.js** (`PdfPages.tsx`, new dep `pdfjs-dist@4.10.38`, legacy build,
  lazy-loaded ~410 kB + 1.4 MB worker): WebKit's iframe viewer showed only page
  1, unscaled, unscrollable (reproduced in the iOS simulator). The file is
  downloaded with `CapacitorHttp.get` because the R2 bucket has no CORS for
  capacitor://localhost. Browsers keep the iframe. Checked: pdf.js renders all
  pages fit-to-width in iOS Safari (simulator). **Not checked: the CapacitorHttp
  download of a real signed R2 URL inside the app** (needs a signed-in coach).
Checked at 375 px light + dark + Arabic in a `zz-coach` harness (deleted):
filter query unchanged (`/api/positions/open?city=…`), unsaved guard → Leave →
form reset, certs deep link. Not seen signed in.

**▶ RESUME HERE (end of session 2026-10-02):** four batches of owner-requested
work are done, verified and **NOT COMMITTED** in either repo (backend: only
`HANDOFF.md` + `src/test/resources/frontend-call-surface.json`; frontend: ~48
paths). First job of the next session: ask the owner to commit/push, then
**backend first** (account abdelrahman-eldeeb), frontend after. Restart the
IntelliJ backend is NOT needed (no backend code changed). The batches, newest
first, are described just below:
4. Coach UI redesign (Home + revenue donut/sheet, Availability hub, Packages,
   My Clients, My Bookings, docked coach nav, `CoachUI.tsx` kit).
3. Waitlist browse button + Login back button removed.
2. My Progress hub trimmed, "My steps", **Apple Health wired into iOS and run
   in the simulator**, Token Buy → Visa `CardPaymentScreen` step.
1. Client Profile menu regrouped (Wallet, My bundles, Waitlist tab in Bookings)
   and "where you're signed in" (`ActiveSessions`) removed from all four roles.
Last results: frontend `tsc` / `vite build` / **69 tests** green,
`FrontendCallSurfaceTest` 3/3, call surface 461 triples; iOS simulator build
green. Graphs updated + merged at the end of the session. Open from these
batches: Google Health Connect needs an Android app (none exists); Arabic
`InfoPlist.strings`; real-iPhone HealthKit test; package photos are low-res
crops; "↑ % vs last month" in the coach draft has no API data; all four batches
not yet seen signed in with real data.

**UNCOMMITTED (2026-10-02), fourth batch — coach UI redesign from the owner's
draft** (frontend only, 0 specialists; no API or business-logic change):
- New kit `src/components/CoachUI.tsx` (Sheet/SheetAction bottom sheet, Switch,
  Stepper, StatusTabs underline tabs with counts, Initials, StatusDot,
  RevenueDonut + `DONUT_COLORS`); `--donut-3` token and `.fl-donut-seg` in index.css.
  Tailwind `/60`-style opacity does NOT work on the `var()` colours — use solid tokens.
- `BottomNav variant="docked"` (coach only): flush bar, hairline, tinted mark;
  clients keep the glass bar (now split into GlassNav/DockedNav).
- **Home:** type-led greeting (+ coach photo if any), filled Scan QR action,
  Today = sessions+classes / distinct clients / DAY revenue, to-do rows, an
  intentional "No sessions today → View upcoming slots" (opens Availability's
  upcoming view), Revenue = total + donut only; tap → `RevenueSheet` with
  period tabs and the breakdown: independent Sessions + Packages, affiliated
  Session packages + Classes; any other non-zero category is added so parts
  always sum to the total. Next Up as an agenda. Dropped: "↑12% from last
  month" in the draft (no previous-period figure in the API).
- **Availability** = hub (Packages link, inline-edit price rows — one row's
  ✓ still saves the whole list, server semantics) + sub-views as history
  entries (`state.view`: hours / oneoff / upcoming). Upcoming = all days grouped
  by date, ⋯ opens a sheet (add external, view bookings, cancel / closed within 6 h).
  `WorkingHoursEditor` rebuilt as a week list with switches (shared with gym Sessions).
- **Packages** = catalogue (All/Active/Inactive, photo, ⋯ sheet for
  deactivate/reactivate/delete) + Create view (type tiles, delivery tiles,
  stepper, large price with per-session/day hint) + Clients view.
  Package photos are 4 crops from the owner's draft (`public/img/pkg-*.jpg`,
  low-res; online → laptop, else by id) — packages have no image field.
- `PackageClientsList` (shared with gym Packages) and **My Clients**: initials
  rows, StatusTabs Active/Expiring soon/Completed (draft's "All" kept as
  Completed — existing semantics), Diet plan / Grocery list / **Message** (new
  on My Clients, same `openForPackage` call) under each client.
- **My Bookings:** Segmented type, StatusTabs with counts, open rows.
Checked at 375 px light + dark + Arabic in a `zz-*` harness (deleted); `tsc`,
build, 69 tests, `FrontendCallSurfaceTest` green. Not seen signed in.

**UNCOMMITTED (2026-10-02), third batch:** Waitlist's empty "Your waitlist"
card lost its Browse gyms button (Bookings' Sessions/Classes tabs already lead to
Explore); the Login screen lost its Back button (the phone's Back and the
"Create an account" link still go to Welcome). `tsc`, build, 69 tests green.

**UNCOMMITTED (2026-10-02), second batch — My Progress, Apple Health, Token Visa step**
(frontend only, 0 specialists):
- **My Progress hub:** "Log today's progress" and "Weight Logs" rows removed. The
  empty "Start tracking" card opens the log form (which lands on the history);
  the filled stats card is now a button (with a "Weight Logs ›" cue) to the
  history + chart, whose header keeps "+ Log". Notes: header "+ Add" removed,
  an in-page "Add a note" button shows under the list (the empty state had one).
  "Health & Steps" renamed **My steps** (`client.healthSteps.title`, AR خطواتي).
- **Apple Health wired into the iOS app** and run in the simulator: Swift moved
  to `ios/App/App/`, `FitLinkBridgeViewController` registers it, **`SceneDelegate`
  now creates that controller** (it built a plain CAPBridgeViewController in code,
  ignoring the storyboard), `App.entitlements` (HealthKit read-only) +
  `CODE_SIGN_ENTITLEMENTS`, `NSHealthShareUsageDescription`. JS fix in
  `nativeBridge.ts`: a native plugin is only on `Capacitor.Plugins` after
  `registerPlugin`, so it registers via the global when `PluginHeaders` lists it
  (+3 tests, 69 total). Probe: available → not_determined → Apple sheet (Steps,
  read) → requested → readDailySteps per day. Simulator build needs
  `CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual DEVELOPMENT_TEAM=` (with
  `CODE_SIGNING_ALLOWED=NO` the entitlement is stripped → "Missing healthkit
  entitlement"). Not done: real iPhone with steps; **Android/Health Connect —
  no Android app exists**; Arabic `InfoPlist.strings` (the camera/location
  strings have none either).
- **Tokens:** Buy now opens the shared Visa `CardPaymentScreen` (a history entry
  on `/client/tokens`, state `payFor`); only Pay calls `startPurchase`, then the
  existing redirect → `?purchase=` → server confirm. Server unchanged; still the
  mock gateway, so Pay succeeds without a real card until Paymob (B2).

**UNCOMMITTED (2026-10-02, after the pushes below): client Profile menu
regrouped + "where you're signed in" removed from all four roles** (frontend
only, plus the backend's `frontend-call-surface.json`). Owner's request, 0 specialists.
Client Profile now lists only: My Progress (now also opens **My diet**), **My bundles**
(`/client/packages` and `/client/memberships` are its two tabs — `Bundles.tsx`,
the tab is the path; a Messages row on the Packages tab opens the inbox),
**Wallet** (new `/client/wallet`: Tokens, My Credit, loyalty points — still red
when credit is negative), Inquiries, Reported sessions. Gone from the menu:
My Profile (the name row opens it), My passes (Home card is now the only door —
it shows whenever there is a pass), Messages, Waitlist (now a third tab of
My Bookings; `/client/waitlist` redirects to `/client/bookings?tab=waitlist`).
`ActiveSessions.tsx` and the `settings.sessions.*` strings deleted; the backend
`GET /api/auth/sessions` / `POST /api/auth/logout-all` and `authApi` methods
stay, so **nobody can now see or end their other sessions from the app** (90-day
cap + daily sweep still apply) — owner's call, flagged. `parentOf` re-pointed
(diet/grocery → health; tokens/credit/referrals → wallet; messages → packages;
passes → home). Checked: `tsc`, build, 66/66 tests, `FrontendCallSurfaceTest` 3/3,
call surface 461 triples; seen at 375 px in a `zz-*` harness (deleted). Arabic
strings for Wallet / My bundles written by Claude — owner may reword.

**Everything is committed and pushed (2026-10-02): backend `8e05d12`,
frontend `2b6fe6a`.** Three client UI redesign batches from owner drafts,
0 specialist agents, all checked at 375 px in stubbed `zz-*` harnesses but
**not yet seen signed in with real data**:
1. §0.0000000000000000000 — onboarding, client Home, glass nav, Explore + backend discovery
   facts (coach starting price / available today / joined; gym monthly price;
   gym search by area/city).
2. §0.00000000000000000000 — My Profile overview + sub-screens, **FitLink avatars**
   (`client_profiles.avatar_key`, migration **phase_cc**, applied to `deeebb`
   and `fitlink_it`, CI baseline now `baseline_2026_10_02.sql`, 98 tables),
   My Progress hub, Health & Steps, Diet.
3. §0.000000000000000000000 — Waitlist, Coach Inquiries, Memberships, Packages, Reported
   sessions, Groceries (photo-led); Loyalty / Credit / Tokens (icon-led).

Last results: **509 unit, 616 IT** (1 accepted skip), frontend `tsc` / build /
**66 tests** green; call surface 465 triples; graphs merged (**10887 nodes**).
**Restart the IntelliJ backend** to serve the avatar field and discovery facts.
Open from these batches: the admin CLIENT-banner audience question (§0.0000000000000000000);
Diet subtitle / empty hints still mention the removed own food/grocery logging;
coach screens still show clients as initials (avatar not on
`ClientDetailResponse`); higher-res photos if the owner wants sharper art.

**How the next session should start:** read this block, then `graphify query
"<question>" --graph graphify-out/merged-graph.json`; the owner's operating
prompt (0 specialists by default, smallest safe change, targeted tests, stop)
is summarised below and still applies. New UI work: map every draft element to
real data, say plainly what doesn't exist, verify in a `zz-*` harness (stubbed
fetch + fake session in localStorage on the `frontend` preview, port 5174 —
stub `/api/clients/{id}/my-ratings` as an object or the post-session prompt
crashes the layout), delete the harness after.

**Pushed 2026-10-01 before those batches:** 360° tour backend `8192cc3` + handoff
`367c3be`, frontend `0976b01`; iOS bundle id `fitlinkapp.org` frontend
`9057271`, handoff `c35e006`.


**Pushed 2026-10-01 — the 360° gym tour (phase_cb, §0.000000000000000000):**
backend `8192cc3`, frontend `0976b01`. Migration applied to `deeebb` and
`fitlink_it`; baseline re-dumped (**98 tables**, build.yml raised). Before the
commit: 509 unit, GymTourIT 13/13, frontend `tsc`/build/66 tests green (full IT
605 green earlier). **Restart the backend** to serve it — the old
`/api/gyms/{id}/areas` routes are gone. Frontend `ios/`: bundle id `fitlinkapp.net` → `fitlinkapp.org`
(owner's change), pushed separately as `9057271`.

Before that, pushed: **rejected certificates deleted after 30 days (phase_ca, end of
§0.00000000000000000)** — backend `0e474bc` (frontend unchanged, `7f2fe65`);
migration applied to `deeebb` and `fitlink_it`,
baseline re-dumped (still 97 tables), 509 unit / 594 IT green. Restart the
backend to schedule the daily sweep (03:30).

Before that, pushed:
**Cloudflare R2 object storage (phase_bz, §0.00000000000000000)** — backend
`270dff2`, frontend `7f2fe65`; graphs merged (10598 nodes); migration applied to `deeebb` and
`fitlink_it`; CI baseline now `baseline_2026_09_30.sql` (97 tables); 509 unit (1 skip: the opt-in live R2 test) /
591 IT green (+ opt-in live R2 test green), frontend `tsc`/build/56 tests green.
The owner restarted the backend on 2026-09-30 and the startup copy moved all 9
inline files in `deeebb` (4 certificates, 4 hero slides, 1 banner) into the dev
buckets (checked: every row has a file id, public URL serves). Coach sign-up is
now rate-limited (5 per IP per hour, `CoachSignupLimiter`) — restart again to
serve it.

Before that: sign-up gender 500 fixed (backend only, §0.0000000000000000 "Gender 500
fixed") — backend `58a5f56`; 496 unit / 581 IT green; graphs merged (10426 nodes). Before it:
optional sign-up pins (gym and coach sign-up forms, §0.0000000000000000
"Sign-up pins") — backend `2349576`, frontend `c6ebe8c`, frontend 52/52.
Restart the IntelliJ backend to serve both.
Before that: location-aware discovery + Explore maps (phase_by, §0.0000000000000000) — backend `8a48bb6`, frontend `9c9e35d` —
migration applied to `deeebb` and `fitlink_it`; call surface 460 triples / 8
role-conditional.
Restart the IntelliJ backend to serve it. Before that: Explore leaderboards
(phase_bx) — backend `a9cb46b`, frontend `cc11183`.
Branches: `backend` (this repo) and `frontend` (repo
`/Users/deeebb/fitlink--frontend`). Graphs updated + merged
(`graphify-out/merged-graph.json`, 10404 nodes). CI baseline
`baseline_2026_09_30.sql` (**97 tables, through phase_bz** — phase_bz adds
the `files` table). Earlier: home-page banners with English/Arabic versions
(§0.00000000000000), checked signed in as admin.

**How the owner wants to work (their pasted operating prompt, 2026-09-26):**
existing app, never restart or redesign it; understand → smallest safe change
→ targeted tests → verify → stop. **0 specialist agents by default**, 1 when it
clearly helps, max 2 (Product Owner / UI-UX / Security / Optimization /
Marketing — Security only for auth/money/QR/entitlement/admin changes,
Optimization only with evidence, Marketing only when asked). No speculative
refactors or audits; document out-of-scope findings instead of fixing them.
The comprehensive audit is already done (`PRODUCTION_READINESS_REPORT.md`,
`PROJECT_ARCHITECTURE.md`) — do not redo it unless asked. Ask the owner only
for real product decisions (e.g. the banners' audience was asked, and changed
the brief).

**Where the product is:** clients pay **by card or FitLink Tokens only** (cash
gone, My Credit not spendable). Card is still the **mock** provider everywhere.
Providers are paid **EGP**: every purchase records a HELD payment / membership
fee with the coach/gym split; admin settles it in Admin → QR codes → Send money
(per-share send, hold, override "Pay now", Send to client, `payout_events`,
ledger `financial_transactions`). Detail: §0.00000000000 → §0.00000000.
**Messaging:** client ↔ coach per package purchase, writable while the package
is live; **live push** over SSE (`LiveEventHub`, `GET /api/events/stream`).
Detail: §0.000000000000. **Banners:** admin-managed 2.6:1 carousel on the
client, coach and gym home pages — each role sees only its own, and only the
banners in the app's language (EN/AR, the owner writes the Arabic ones);
ACTIVE + optional start/end window + target still open; real DELETE; images as
data URLs in the row (no R2). Admin → Banners (Dashboard link). Detail:
§0.00000000000000. **Leaderboards:** Top 10 coaches (Coaches tab) / Top 10
gyms (Gyms tab) on client Explore, collapsed dropdowns, ranked on 90-day
performance, never money; hidden until 10 coaches each have 10,000 EGP
credited earnings, then latched on (`leaderboard_state`). Detail:
§0.000000000000000.

**Open items (owner's):**
T. **360° tour (phase_cb, §0.000000000000000000) — not yet seen signed in or with real
   panoramas.** No gym in `deeebb` has a tour. Steps are in that section.
   Defaults taken, owner may change: edits to a published tour are live at
   once (unpublish to rework privately — no separate draft copy); no tour
   name/description; server-mediated upload (not direct-to-R2 presigned).
R2. **Object storage follow-ups (phase_bz, §0.00000000000000000):** (a) after
   the backend restart, check the migrated pictures/certificates show, then a
   later phase clears the old inline TEXT columns; (b) CORS rule on
   `fitlink-dev-public` DONE 2026-09-30 (verified: the three dev origins get
   Allow-Origin, others none);
   (c) before launch: production bucket pair + its own token + a custom domain
   on the public bucket (prod refuses `r2.dev`); (d) coach sign-up rate limit
   DONE (5/IP/hour); rejected certificates deleted after 30 days DONE
   (phase_ca, pushed `0e474bc`).
0. **Location feature — not yet seen signed in.** No gym or coach in `deeebb`
   has a pin yet, so no distances or map pins show until one does. As a gym:
   Profile → "Location on the map" → drop the pin → Save (same as a coach). As
   a client: allow location → Home says "Gyms near you" with km; Explore → Map.
   Pins can be dropped at sign-up (optional) or later on the Profile.
   Decisions taken by default (§0.0000000000000000):
   Leaflet + OSM tiles, pin picker (no provider GPS), gym coach falls back to
   the gym's pin, no default radius. **OSM's tile policy forbids heavy
   production use** — pick a tile provider before launch (`TILE_URL`).
1. **Paymob** — only `MockPaymentProvider` exists (readiness blocker B2; needs a
   merchant account + sandbox keys). Token purchases are refused in prod until then.
2. **Reversing a payout already sent** — not built.
3. **Not yet seen signed in:** Arabic on the client Token screens; banners on
   real client / coach / gym home pages (incl. the Arabic switch swapping them),
   banner ↑/↓ reorder and edit. **`deeebb` banner 1 "[Test] Home Coaching"**
   (CLIENT, EN, live) is left for the owner to see on a client home — delete it
   from Admin → Banners afterwards.
4. Readiness blockers B7 (email), B8 (legal/consent), FL-09 (deployment — last,
   by owner decision §0.0000). `PRODUCTION_READINESS_REPORT.md`: 🔴 not ready
   (header still the 2026-09-18 re-issue — refresh when a readiness item changes).
5. Messaging limits: live push + message rate limit are **in-memory, per
   instance**; the production proxy must not buffer `/api/events/stream`
   (FL-09); no admin moderation of messages. Two "[Test]" messages sit in
   `deeebb` conversation 1 (owner's client ↔ Ahmed Tamer).
6. **WHOOP integration — OPEN FEATURE, NOT STARTED IN CODE.** Owner decisions
   taken; paused while they register the WHOOP developer app. Ask which
   redirect URL they registered. Everything to resume is in §0.0000000000000.
7. Banner decisions left open: in Arabic the text sits on the right over the
   photo (photo not mirrored — the owner supplies Arabic photos); no
   drag-and-drop ordering (↑/↓); no carousel auto-advance.
8. **Leaderboards — not seen live:** `deeebb` has 6 coaches, so the boards are
   hidden there (correct pre-activation state). To see them:
   `INSERT INTO leaderboard_state VALUES (1, now());` in `deeebb`, restart
   the backend, open Explore as a client; delete the row after. Owner
   decisions left open: score weights are defaults (`fitlink.leaderboard.*`),
   no admin screen / off-switch (delete the row), ranks show "#4" not Arabic
   digits, gym score ignores affiliated coaches' sessions.

**Run it:** Postgres.app on **5434** (start by hand after a reboot); backend on
8080 (owner runs it from IntelliJ — **restart it after backend changes**, it
does not hot-reload); Vite on 5173. Maven with **JDK 21**:
`JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home ./mvnw -o -Pit clean verify`.
Single IT: `-Dit.test=BannerIT -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false`;
several unit tests: `-Dtest='A,B'` (comma, not `+`). Last results
(2026-09-26 night, after phase_bx): 488 unit, 570 IT green (skips: the accepted FL-20 probe,
plus `ClassWithoutCoachCancelledIT.guardsInsideTheWindow` which skips itself
near midnight); frontend `tsc`, `vite build`, `npm test` 36/36; call surface
458 triples, 8 role-conditional (the test caps that list at 8 — put role-only
calls in the role's own screen). After adding frontend API calls run
`npm run call-surface` (writes the backend's `frontend-call-surface.json`).

**Traps:**
- IntelliJ compiling into `target/` during a Maven run gives fake
  `ClassNotFoundException`s for app classes — `clean verify` again.
- API JSON omits null fields — tests must treat a missing key as null.
- Every Bean Validation constraint needs its own `message=` —
  `ValidationMessageCoverageTest` fails on a bare `@NotNull`.
- New migrations → apply to `deeebb` and `fitlink_it`, re-dump the CI baseline
  (`db/baseline_2026_10_02.sql`: keep its hand-written ~80-line header, replace
  the body with `pg_dump -h localhost -p 5434 -d fitlink_it --schema-only
  --no-owner --no-privileges | grep -vE '^\\(restrict|unrestrict) '`; under a
  new date on a new day), load it into a scratch DB to count tables, and raise
  the count in `.github/workflows/build.yml` (now 98).
- Never load an entity before its `findByIdForUpdate` in the same transaction.
- Files live in Cloudflare R2 (phase_bz). Screens still send base64 data URLs;
  store them only through `FileStorageService.store/replace` (never set a
  `*_file_id` yourself), and read them with `files.urlOrInline(file, inline)` —
  inside a transaction, the `StoredFile` association is lazy. Private files come
  back as 15-minute signed URLs, so never cache or persist a URL.
  Without the R2 keys in `application-local.properties`, uploads get a 503.
- Claude may not type passwords: signed-in checks run in the owner's Chrome via
  the Claude-in-Chrome extension (its own tab group; localStorage is per origin,
  so a new tab on the same origin is signed in). Two roles at once: one on
  `localhost:5173`, the other on `127.0.0.1:5173` — **ask which origin holds
  which role** rather than guessing (on 2026-09-26 admin was on 127.0.0.1).
  Native `window.confirm` freezes the automation — the owner clicks those
  (FitLink's own `ConfirmModal` is fine). `file_upload` on a hidden input works
  for image uploads from the scratchpad.
- For a visual check without signing in: a temporary `zz-*.html/.tsx` harness
  in the frontend root rendering the real component, served by the `frontend`
  preview (Vite 5174) — delete it afterwards.
- ITs that open live streams must `LiveEventHub.closeAll()` after each test.
- Push backend first, frontend only after; GitHub account **abdelrahman-eldeeb**
  (`gh auth switch --user abdelrahman-eldeeb` if "Repository not found").
- After code changes: `graphify update` the repo(s) touched, then
  `graphify merge-graphs graphify-out/graph.json /Users/deeebb/fitlink--frontend/graphify-out/graph.json`.

---

## 0.000000000000000000000 2026-10-02 — nine trainee utility screens (owner drafts) — pushed 2b6fe6a

Owner brief: the SECOND draft image is the master for Waitlist, Coach
Inquiries, My Memberships, My Packages, Reported sessions and Diet/Groceries
(photo-led cards); Loyalty Points, My Credit and Token Wallet stay deliberately
icon-led (no photography). 0 specialist agents. Frontend only.

- New shared pieces: `components/PhotoCard.tsx` (`PhotoCard` — provider
  picture via `VenueImage` with title/subtitle overlay, status pill, round
  `PhotoAction` buttons, white body; `StatusPill`; `InfoLine`),
  `hooks/useProviderImages.ts` (coach photo / gym cover by id, each looked up
  once via `coachesApi.getById` / `gymsApi.getById`, failures remembered as
  null → fallback), `components/DayStrip.tsx` (5-day ‹ › strip, picked day in
  the middle; tapping it opens the native calendar), now used by Meals and
  Groceries (replaces the batch-2 `DateStepper`).
- **Memberships:** gym cover card → `/client/gym/{id}`; expiry + purchase
  lines; existing `CardRating` / dispute verdict unchanged.
- **Packages:** coach photo card → `/client/coach/{id}`; message is now a
  round button on the photo (the text "Message X" button was removed as a
  duplicate); session progress bar; `PackageUsagePanel`,
  `PackageRequestActions`, rating, disputes unchanged.
- **Coach Inquiries:** avatar (coach photo or silhouette), status pill, "View
  coach profile →" (existing route), date, quoted message; Accept/Decline kept.
- **Waitlist:** hero `public/img/waitlist-hero.jpg` (cropped from the owner's
  draft, its baked-in text blurred away; our hourglass icon sits over the
  ghost of the draft's), Active offers (with countdown/claim as before),
  "Your waitlist" list with Leave; empty state keeps Browse gyms & classes.
- **Reported sessions:** compact cards with a provider thumbnail — the ids come
  from the client's own bookings / packages / memberships / class
  registrations, fetched only for report kinds present. **No date on open
  reports**: `DisputeResponse` has no created date (only `resolvedAt`).
- **Groceries:** DayStrip, "Today's groceries" + "x of y" bar,
  `public/img/groceries.jpg` (cropped from the draft) on the empty day, Ask
  <coach> when eligible. **The draft's "+ Add items" / "write your own list" is
  NOT offered** — own grocery lists were removed earlier.
- **Loyalty / Credit / Tokens:** big icon + balance, no card around it;
  Loyalty's referral link is an expandable row (copy / unavailable message as
  before); Credit's explainer in a tinted info box; Token packages as icon
  cards with Buy; history in one rounded list. Purchase/redeem/pay logic
  untouched.
- Checked at 375 px in a `zz-utility` harness (stubbed fetch, fake session):
  all nine screens. Harness deleted. **Not seen signed in with real data.**

---

## 0.00000000000000000000 2026-10-02 — trainee profile / progress / diet redesign + avatars (phase_cc) — pushed 8e05d12 / 2b6fe6a

Owner brief (pasted prompt + a 12-panel draft image). 0 specialist agents.
Owner answers (asked first): avatar **saved on the server**; **Claude draws an
SVG set**; weight logs and notes stay **add-only** (no edit/delete — the draft's
trash/pencil icons and Recovery/Wellbeing/General note categories were left out:
a note is still Injury or Medical); **Health & Steps and Diet** redesigned too;
**no photos** cropped from the draft (too small) — goals and workouts use icons.

**Backend (phase_cc):** `client_profiles.avatar_key VARCHAR(32)` nullable.
`UpdateClientProfileRequest.avatarKey` — `@Pattern [a-z0-9-]{1,32}` with a
message; **null leaves it untouched** (older callers can't wipe it).
`ClientProfileResponse.avatarKey` (own profile only — not on
`ClientDetailResponse`, so coaches don't see it yet). `ClientAvatarIT`: save +
read back, omitted keeps it, bad key 400 + unchanged, another client 403/404.

**Frontend:**
- `components/FitAvatar.tsx` — 12 flat SVG avatars (keys `a01`–`a12`; keys
  must stay stable), `FitAvatar` (null → neutral brand silhouette),
  `CoachAvatar` (coach photo, else the silhouette — never an initial),
  `AvatarPicker` bottom sheet (preview, radio grid, "Use this avatar"; saves
  through the existing PATCH with gender + saved city, training lists omitted).
- `pages/client/EditProfile.tsx` rewritten as **My Profile overview** (avatar,
  name, city, email; Age/Gender/Born strip; "Your fitness focus" tiles; About
  you rows; Training background rows) + sub-screens in `location.state.view`:
  `about` (city save), `goals` (2-col icon grid, sticky "Save N goals"),
  `inquiries` (two radio rows, saves on tap as before; "Blocked" renamed
  **Private** in the copy only), `coaches` / `gyms` (current list with remove,
  FitLink|Other switch, search, results selectable in place with a check, Add +
  Save). All save calls unchanged. **Guard:** the unsaved-changes guard still
  fires on leaving a sub-screen; choosing Leave reverts that screen's drafts to
  the last-saved values (effect on `view`).
- `Profile.tsx` (tab) — header is now the avatar + name, linking to My Profile.
- `pages/client/Health.tsx` rewritten as a **hub** (overview: latest weight +
  change since first entry, height, activity; workouts-logged / notes counts;
  rows with previews: Log, Weight + sparkline, Notes, Workouts, Health & Steps;
  My Runs last) + views `log` (unit fields, activity bottom sheet; save goes to
  `weight`, replacing the entry), `weight` (1M/3M/6M/1Y, current + change, SVG
  area chart, recent logs with coach annotations, BMR at the end), `notes`
  (All/Injury/Medical filter, timeline, PDF link; add in a bottom sheet),
  `workouts` (Upcoming|Completed segmented; rows with an icon from the plan
  name — `lib/fitnessIcons.tsx` — date · time · duration · coach; expand in
  place; Completed is now a list instead of the date dropdown), `steps`
  (`<HealthSteps embedded />`). All data loading/logic unchanged.
- `components/HealthSteps.tsx` — `embedded` prop; connect/web prompts restyled
  with a "What you'll get" list limited to what exists (today's steps, 7 days,
  stays on the phone). Draft's distance / active time / calories **not shown —
  FitLink reads steps only.**
- `pages/client/Diet.tsx` — shared `components/Segmented.tsx` for Meals |
  Groceries and the history buckets, ‹ date › stepper (native picker behind
  the calendar), empty-day composition with "Ask <coach>" when eligible. No
  "Log a meal" (own food logging was removed earlier).
- `index.css` — `fl-sheet-up / fl-fade-in / fl-pop / fl-view-in` (cut by the
  existing reduced-motion rule). Locale keys under `client.avatar.*` and new
  top-level `trainee.*` (EN + AR, Arabic plurals).
- Checked at 375 px in a `zz-trainee` harness (stubbed fetch, fake session):
  every view, guard + revert, avatar save, log → weight, Arabic RTL, dark mode,
  empty states. Harness deleted. **Not seen signed in with real data.**

**Left for the owner / out of scope (noted, not changed):** the Diet subtitle
and its "Upcoming" empty hint still say "your own" / "log your food" though own
logging was removed; coach-side screens still show clients as initials (the
avatar isn't on `ClientDetailResponse`); the draft's per-goal photos and hero
photos need higher-res images if wanted.

---

## 0.0000000000000000000 2026-10-02 — client UI redesign batch + Explore discovery facts — pushed 8e05d12 / 2b6fe6a

Owner drafts (photos in chat) applied screen by screen; 0 specialist agents.
All checked at 375 px in temporary `zz-*.html/.tsx` harnesses (real components,
a stubbed `fetch` + fake session in localStorage on the 5174 preview origin —
cleared afterwards, files deleted). Signed-in checks with real data NOT done.

**Onboarding (`pages/auth/`):**
- `Welcome.tsx` — slides: logo top; dots, then the bold headline directly
  above Get started; "Already have an account? Log in" below it. The slide
  body sentence was removed (keys `welcome.slide.*.body` deleted).
- Get started → **role picture** (`public/img/join-roles.jpg`, the owner's
  740×1600 three-panel image with baked-in English headlines) as a history
  entry (`state.roles`), its own Back pill. The picture arrives as a
  **layered diagonal wipe** (cyan slice leads each photo slice, alternating
  sides, ~0.8 s) only when Get started is pressed (a `wipeIn` ref), not on
  Back/refresh/reduced motion. Tap areas are SVG polygons in image pixels
  (`components/JoinArt.tsx`: `JOIN_PANELS` points + zoom `frame`s).
- Tapping a panel zooms into it (viewBox rAF, 650 ms, then blur 8px + scrim)
  and opens `/register/{client,coach,gym}` with `state.fromRoles`; the sign-up
  pages are wrapped in `components/SignupScene.tsx` (same frame as background,
  blurred because the crop is small and carries headline text; form on a
  translucent sheet that slides up). Old white role tiles removed.
- `Login.tsx` — `public/img/login-bg.jpg` is the whole background; content
  in a `dark` subtree (dark tokens), inputs transparent with light outlines
  (`[&_input]:!bg-transparent`), no card. The account-link prompt branch is
  untouched (light status bar only via a child `LightStatusBarText`).
- Owner may still send: an Arabic role picture, higher-res (≥1290 wide)
  role/login/hero photos, clean per-role sign-up photos (would allow less blur).

**Client Home (`pages/client/Home.tsx`)** — draft layout: header (logo, bell,
"Hey, X", "Your week" + See all pill), **WeekStrip** (Mon–Sun, today picked,
dots on days with CONFIRMED future bookings, side panel = picked day's session
or "Next: …"; Arabic uses narrow weekday names), compact **Your passes** row
(same `hasPasses` rule), **HeroBanner** (`public/img/home-hero.jpg`, cropped
from the draft, 448×286 — soft; live EN/AR "TRAIN ON YOUR TERMS." text),
**What are you looking for?** (labels: Private training / Class / Gym
membership; keeps the entitlement-aware `sessionTo`/`classTo` routing), rails
restyled (`VenueCard` variants `rail` / `overlay`, icon fallback instead of
the giant initial via `VenueImage.fallbackIcon`; class cards use the gym's
cover when that gym is in the gyms rail). **`HomeBanners` removed from the
client home** (owner: "replace existing banner") — Admin → Banners can still
create CLIENT banners that now show nowhere: **open owner question** (hide the
CLIENT audience in admin, or show them elsewhere?). `Rail` got `scroll-px-5`
(first card used to snap to the screen edge). Old PrimaryAction tiles and the
upcoming-sessions list are gone (keys deleted).

**Bottom nav (`components/BottomNav.tsx`, all four roles)** — floating glass
bar (color-mix surface 62% + backdrop blur), a frosted lens behind the active
tab (`inset-inline-start` transition, RTL-safe), **drag along the bar** moves
the lens live and opens the tab under it on release (click swallowed after a
drag; `navigator.vibrate` tick on Android). Swipe is on the bar only — page
swipe would fight the Home rails and the Explore map (offered to the owner).
Fixed the inactive colour (`text-ink-400` is not a defined shade → was
near-black). Only the client's 4-tab bar was looked at in the browser.

**Explore (`pages/client/Explore.tsx`, rewritten)** — header (title, coaches-tab
subtitle, Map/List toggle = existing `ProviderMap`), Coaches|Gyms switch ABOVE
search, search (coaches: name; gyms: **name, area or city** — backend), quick
chips (Near you = nearest-first toggle or the location prompt; 4.5+; Filters
with active-count badge), **Explore shortcut cards** per tab (coaches: Near You
→ coach map, Top Rated → highest first, Available Today → `availableToday`,
New Coaches → `joinedAt` desc; gyms: Near You → gym map, Top Rated → ≥4.5,
highest first), "Recommended for you" (6 then See all). **Bug fixed:** Near You
on Coaches used to jump to the gyms map. Coach card: photo, rating, ● Online,
avatar (same photo — only one exists), name + Top Coach, specialty, distance ·
Available today, bio line, tags, **From EGP X / session**, chevron. Gym card:
photo, rating, area · city, tags = classes the gym runs (from
`listUpcomingAcrossGyms(200)`), distance, **From EGP X / month**. **Filters
sheet** (`Dialog` bottom sheet): coaches = min rating, open-slots switch,
specialty (search + lead chips, no "Popular", See all), session format
(Online = `onlineOnly`; In-person = client-side `!inPersonPaused`), packages
(+durations/counts/price range); gyms = min rating, "running classes" switch,
class type. **No location section, no distance/radius, no city field**
(owner: the map covers location). "Show N results" = live count. No heart
(no favorites feature), no "Open now" / facilities (no gym hours or amenities
data) — told to the owner. Category images cropped from the owner's photos
(`public/img/explore-*.jpg`). `tests/leaderboard` assertion updated to the new
`navigate(\`/client/gym/${g.id}\`)`.

**Backend (no migration):**
- `CoachProfileResponse` += `startingPriceEgp`, `availableToday`, `joinedAt`
  (record order: after `distanceKm`; `withDiscovery(...)`). Filled on
  `GET /api/coaches/recommended` only, by `CoachServiceImpl.withDiscoveryFacts`
  — two batched queries: `CoachSessionPricingRepository.findByCoachIdInAndSessionTypeIdIn`
  (+ `GymSessionPricingRepository.findByGymIdInAndSessionTypeIdIn` fallback for
  gym coaches) and `AvailabilitySlotRepository.findCoachIdsWithOpenSlotOn`.
  Starting price = lower of in-person (unless `inPersonPaused`) and online
  (only if `offersOnline`) one-to-one prices. `joinedAt` = coach_profiles
  `created_at` (also on `toResponse` and the admin copy).
- `GymResponse` += `startingMonthlyPriceEgp` (cheapest active gym-wide tier,
  price × 30 / duration, CEILING to whole EGP; coach-specific and inactive
  tiers excluded) on `GET /api/gyms/search` via `GymServiceImpl.withMonthlyPrices`
  + `MembershipTierRepository.findActiveGymWideByGymIds`. `GymRepository.search`
  free text now matches name OR area OR city (also affects the coach sign-up
  gym directory — harmless).
- ITs: `CoachDiscoveryFactsIT` (3; the today test skips after 22:00),
  `GymDiscoveryFactsIT` (2).

**My Bookings (`pages/client/MyBookings.tsx`)** — new shared
`components/BookingCard.tsx` (shell, header with floated status, DetailRow,
CardActions/CardAction). Session card: coach photo/name/specialty (each coach
fetched once via `coachesApi.getById`), bold date, time | In person/Online,
gym link, **Included in package / Included in membership** or the real price
(never "EGP 0.00"), View coach profile / View workout plan (still expands in
place), `CardRating` (new optional `starSize`/`roomy` props) — pick a star →
review + Submit → existing endpoint; verified no POST on pick. Class card: gym
cover (via `gymsApi.getById`) as the image, class name, "with coach", date,
time, gym, View gym profile; no price line (no data). All disputes / redeem /
cancel / report / reschedule branches kept.

**To finish:** owner's commit (backend first as abdelrahman-eldeeb), a
signed-in look at each screen with real data, the open banner question, and
optionally the photo upgrades above.

---

## 0.000000000000000000 2026-09-30 — 360° gym virtual tour (phase_cb) — pushed 8192cc3 / 0976b01

**Brief:** owner's "360° gym virtual tour implementation" prompt — a Street-View
style multi-scene tour: admin uploads panoramas, places arrows visually,
previews, publishes; clients/coaches walk it on the phone (gyroscope,
fullscreen, zoom); only PUBLISHED tours visible.

**What existed:** `gym_areas` (one R2 panorama per area) + `gym_area_links`
(max one per FORWARD/RIGHT/BACK/LEFT, drawn at fixed yaws), Photo Sphere Viewer
5.15 pages for admin/gym/client/coach. Found on inspection: **clients and
coaches got 403 on `GET /api/gyms/{id}/areas`** ("areas" was never in
OwnershipGuard.PUBLIC_GYM_READS — why the tour "never worked"), every gym
manager could write its own tour through the API although the screens said
"curated by FitLink", no draft/publish, no tests.

**Data (`phase_cb_gym_tours.sql`, idempotent):** new `gym_tours` (one per gym:
status DRAFT|PUBLISHED, `start_area_id` ON DELETE SET NULL, `published_at`;
CHECK published ⇒ start set). `gym_areas` += `initial_yaw`/`initial_pitch`
(radians, CHECKed), `thumbnail_file_id` (files FK, unique), `updated_at`.
`gym_area_links` += `yaw`/`pitch` (backfilled from direction; NOT NULL,
CHECKed), `label` (60), `updated_at`; `direction` now nullable/legacy; unique
per direction → **unique (from_area_id, to_area_id)**. Gyms that already had
areas would get a PUBLISHED tour (none did). Table names kept — no duplicates.

**Backend (`gym/`):** `GymTourService` (only writer; every write takes
`findByGymIdForUpdate`, the first upload locks the gym row; returns the whole
tour), `GymTourController` `GET /api/gyms/{gymId}/tour` (published for all
roles; draft only admin + that gym's manager; otherwise the same 404 as "no
tour"), `AdminGymTourController` `/api/admin/gyms/{gymId}/tour`: GET, DELETE,
POST publish|unpublish, PUT start, POST/PATCH/DELETE areas, POST/PUT/DELETE
areas/{areaId}/links[/{linkId}]. Publish refuses: no areas, no start, a
missing panorama, a cross-gym arrow. Deleting the start area moves start to
the next; deleting the last area drops the tour to DRAFT. Uploads stay on the
house path (base64 → `FileStorageService.store`, purpose GYM_PANORAMA,
public) — **not** presigned direct upload, which would skip the byte checks and
EXIF/GPS stripping. Panorama must be JPEG/PNG, 1.9–2.1:1, ≥2048 wide
(`StoredDocumentPolicy.imageDimensions`, new); thumbnail ≤1024 wide.
Removed: `GymAreaServiceImpl` (+ its /areas controller), OwnershipGuard
`areaId`/`linkId` cases and their AccessLinkRepository queries (admin-only now;
non-admins fall to `default: false`). RolePolicy `GET /api/gyms/*/tour` ANY.

**Frontend:** `@photo-sphere-viewer/virtual-tour-plugin` + `gyroscope-plugin`
added; all four PSV packages **pinned to exactly 5.15.0** (TourViewer clears the
plugin's private `state.loadingNode` on unmount to stop an uncaught TypeError
when a scene is still loading — re-check on any upgrade). `TourViewer` (2D
hotspots at their yaw/pitch, fade + turn toward the arrow, keeps heading, picker
jumps face the opening view, preloads only linked scenes, gyroscope button
hidden where unsupported, ? help, fullscreen), `PanoramaViewer` (editor:
tap-to-place, selected/pending markers), `panoramaShared` (hotspot DOM,
labels via textContent), `TourAreaStrip`, `TourHelp`, `lib/tour.ts` (pure, tested;
area names HTML-escaped before PSV — its tooltip/gallery would render them as
HTML), `api/gymTours.ts`. Pages: admin `GymTours.tsx` rewritten (status +
publish/unpublish/preview/delete, add area with 2:1 check + thumbnail, area
editor: Add navigation point → tap → destination/label; select arrow → move /
retarget / delete; Opening view = current camera; Make start; rename; replace);
client/coach `GymTour.tsx`, gym `Tour.tsx` (shows Draft/Published note), both
GymDetail pages show the tour only when `getTour` returns one. EN/AR strings
under `client.gymTour.*` and `gym.tour.*` (admin English-only).

**Tests:** `GymTourIT` 12 (5-area walk-through, only-admin-writes ×4 roles,
old routes gone, draft visibility, no-tour, link rules, panorama validation +
R2 objects, area edits, publish rules, start area, delete tour, first-upload
race); `tests/tour/tour.test.ts` 10. Visual check in a temporary harness
(deleted): arrow walk Entrance→Reception, strip jumps, tap-to-place yaw,
help dialog above the viewer at 375 px — two fixes came from it (`isolate`
on the viewer; exit fullscreen before help).

**Security review (1 specialist, targeted):** no critical/high. Fixed: the
first-upload race (gym-row lock + test), WebP skipping the shape checks (JPEG/PNG
only now), latent XSS via PSV node names (escaped). Accepted: draft panoramas
sit in the public bucket under unguessable UUID keys (panoramas are public by
design); an unpublished tour's already-loaded URLs keep working.

**To see it (owner, after restarting the backend):** admin → Dashboard → 360°
Tours → pick a gym → upload 2+ real equirectangular JPEGs (2:1, e.g.
4096×2048) → open an area → Add navigation point → turn to the doorway → tap →
pick destination → Save; repeat back the other way; Opening view; Preview;
Publish. Then as a client: the gym → 360° Tour tab → Start. On a phone, the
compass-like navbar icon turns on motion (iOS asks permission). The R2 CORS
rule on `fitlink-dev-public` (done) is what lets the viewer fetch panoramas.

**Way back (2026-10-01):** a new arrow can also draw the return arrow
(`SaveTourLinkRequest.withReturn`, checkbox ticked by default in the "New
arrow" card). It goes in the destination at the same pitch and yaw + π — behind
the visitor, since walking in keeps their heading — and is skipped when the
destination already leads back. A guess: right when both panoramas were shot
facing the same way, otherwise the admin moves it. GymTourIT 13.

**iPhone / iOS app (2026-10-01):** iPhone WebKit has no element Fullscreen API,
so PSV fakes fullscreen with a fixed box (`.psv-fullscreen-emulation`);
`index.css` now squares its corners and pads its navbar by the safe-area
insets (home indicator, landscape notch). Capacitor already grants motion
permission (`WebViewDelegationHandler`) and enables element fullscreen; the R2
CORS rule already allows `capacitor://localhost`. Checked on the iPhone 17 Pro
simulator in Safari with a temporary harness: renders, motion button shown,
fullscreen, tap-arrow walk. Not yet run inside the built app (needs
`npm run ios:build` + a signed-in account).

**Not built / limits:** no progressive low→high-res load (thumbnail shows in
lists only); no drag-to-move (select → Move → tap); area order is upload order;
production needs the prod bucket + custom domain (R2 item c) and that domain in
the prod CORS rule.

---

## 0.00000000000000000 2026-09-30 — Cloudflare R2 object storage (phase_bz) — committed and pushed (backend 270dff2, frontend 7f2fe65)

**What:** every uploaded file moves out of base64 TEXT columns into Cloudflare
R2. Nine columns: certificates, health-note PDFs, portfolio photos, penalty
evidence (PRIVATE: 15-minute signed URLs) and coach photo, gym cover, panoramas,
hero slides, banners (PUBLIC: permanent URLs). Full design and its differences
from the original plan: FILE_SECURITY.md §4a.

**Owner decisions (2026-09-30):** all columns now; portfolio photos private;
copy existing files into R2. Dev buckets `fitlink-dev-public` /
`fitlink-dev-private`, public URL `https://pub-8a05335db706421ba19551b647557fbc.r2.dev`,
keys in `application-local.properties` (dev token, bucket-scoped; the owner
accepted that the dev keys were pasted in chat — never do that with prod).

**Code:** `file/` (FilePurpose, StoredFile, FileStorageService,
ImageMetadataStripper, InlineFileMigrator), `provider/storage/` (R2StorageProvider,
R2StorageConfig; StorageProvider gained `publicUrl` and a visibility on get/delete),
`db/phase_bz_object_storage.sql`, AWS SDK v2 `s3` + `url-connection-client`
2.46.7 in the pom (Netty/Apache transports excluded). ProductionSafetyCheck
requires the six `fitlink.storage.r2.*` settings (env `R2_*`) and refuses an
`r2.dev` public URL. Frontend: `src/lib/storedFile.ts` (`fileSrc`, `isImageDoc`);
certificate/admin-document viewers use the new `contentType` field; the
health-note download link uses `fileSrc`.

**API:** unchanged shape. Upload fields still take data URLs; the same fields
now return URLs. Certificate responses and admin document detail gained
`contentType`. A picture field accepts: a data URL (new upload, old object
deleted after commit), its own current URL (no change — edit forms echo it), or
blank (remove). Any other link → 400. Wrong file type for the slot → 400.

**Behaviour changes worth knowing:** health-note PDFs, portfolio photos, penalty
evidence and hero slides are now validated (they were not); photo metadata is
stripped (GPS etc.; JPEG orientation kept); deleting a banner, portfolio photo,
panorama or replacing a picture removes the object; certificates and penalty
evidence keep their bytes (soft-deleted row only). A failed request deletes the
object it uploaded.

**Startup copy:** `InlineFileMigrator` runs on ApplicationReadyEvent when R2 is
configured (`fitlink.storage.migrate-inline-files`, off in ITs): rows with an
inline value and no file id are copied, one transaction each; failures stay
inline and retry next start; the inline value is kept as the rollback.

**Tests:** `FileStorageIT` (7), `ImageMetadataStripperTest` (10),
ProductionSafetyCheckTest `Storage` (2), BannerIT updated (+2), frontend
`tests/files/storedFile.test.ts` (4). ITs use `it/support/TestStorage` (recording
fake, reports configured). Live: `./mvnw test -Dtest=R2StorageProviderLiveTest -Dr2.live=true`
round-trips both dev buckets (green 2026-09-30).

**Security review (1 targeted specialist):** fixed — WebP stripping was
quadratic in crafted input (anonymous DoS via coach sign-up; now linear, VP8X
must be first and single); JPEG trailers after end-of-image and non-ICC APP2
(MPF) were kept (now dropped). Then, on the owner's go-ahead, coach sign-up
was capped at 5 successful sign-ups per IP per hour (`CoachSignupLimiter`, 429;
failures do not count; `LocationDiscoveryIT.coachSignUpRateLimited`).
Documented, not fixed (FILE_SECURITY §4a): PDF metadata, file-id/purpose DB constraint,
signed-URL names.

**Rejected certificates after 30 days (phase_ca, owner decision 2026-09-30,
"delete after 30 days"):** `db/phase_ca_rejected_certificate_retention.sql` adds
`rejected_at` to `coach_profiles` and `coach_certifications` (set on reject,
cleared on approve; rows already rejected got the migration date).
`RejectedCertificateSweeper` (daily 03:30, SchedulerLock) deletes the R2 object
and any inline `pdf_data` of a certificate rejected 30+ days ago, or of any
certificate of a coach account rejected 30+ days ago; the rows stay with
`files.bytes_removed_at` set, and `FileStorageService.url` returns null for such
a file so screens show "not available". Taken by default and worth confirming:
PENDING sign-ups are never deleted (they wait on admin, not abandoned); an
upload younger than 30 days is kept even for a rejected coach; rejected
health-note PDFs are not covered. Tests: FileStorageIT +3.

**Manual, owner — DONE 2026-09-30, verified:** CORS on `fitlink-dev-public` so the tour viewer can fetch
panoramas — dashboard → R2 Object Storage → `fitlink-dev-public` → Settings →
CORS Policy → Add CORS policy → JSON tab → paste → Save. Check with
`curl -sI -H "Origin: http://localhost:5173" <a public file URL>`: the reply
should carry `access-control-allow-origin`. Policy:
`[{"AllowedOrigins":["http://localhost:5173","http://127.0.0.1:5173","capacitor://localhost"],"AllowedMethods":["GET","HEAD"],"AllowedHeaders":["*"],"MaxAgeSeconds":3600}]`
(add the production origin later).

## 0.0000000000000000 2026-09-29 — Location-aware discovery + Explore maps (phase_by) — committed and pushed (backend 8a48bb6, frontend 9c9e35d)

Owner brief 2026-09-29 ("LOCATION-AWARE DISCOVERY + MAP FEATURE"). The client's
phone gives their CURRENT position; gyms and coaches have FIXED pins; Home's
rails, Explore's lists and Explore's new maps all rank by the same server-side
distance. The owner interrupted the product questions and re-sent the brief, so
these were **decided by default** — revisit if the owner disagrees:
- **Map library: Leaflet 1.9 + OpenStreetMap tiles**, lazy chunk (43 KB gz),
  no API key. Production needs a tile provider (OSM usage policy) —
  `src/components/map/leaflet.ts` `TILE_URL`.
- **Providers set their pin on a map** (gym Profile / coach Profile → "Location
  on the map"), never from device GPS (brief). Own endpoints
  `PUT /api/gyms/{id}/location`, `PUT /api/coaches/{id}/location`
  (`{latitude, longitude}`, both null clears) — owner-only through the existing
  RolePolicy catch-alls + OwnershipGuard (other owner → 404, wrong role → 403).
- **A gym-employed coach without their own pin is shown at their gym's** —
  derived at read time (`ProviderLocations.of`), `locationFromGym: true`.
- **No default radius**; `sort=distance` = nearest first, unpinned providers
  last in their previous order. Explore Refine has Distance chips (2/5/10/25 km)
  and a "Nearest first" switch, shown only when a position is known.

**Backend.** `common/geo`: `GeoPoint` (validates range, both-or-neither),
`GeoDistance` (Haversine, km, 2 dp), `NearbyQuery` (latitude, longitude,
radiusKm ≤ 200, sort=distance; applied LAST over what every other filter kept),
`ProviderLocations`, `LocationRequest`. Wired into `GET /api/gyms/search`,
`GET /api/coaches/search`, `GET /api/coaches/recommended` (optional params —
old callers unchanged). `GymResponse` / `CoachProfileResponse` gained
`latitude`, `longitude`, `distanceKm` (+ coach `locationFromGym`); the client's
own coordinates are never in a response. Distance is computed in Java over the
list the existing query already loads (Alexandria-only, no N+1 added) — the
migration header says when to move it into SQL/PostGIS. Gym sign-up's lat/lng
is now range-checked. `MethodArgumentTypeMismatchException` → 400 (was 500
app-wide, e.g. `?latitude=abc`). Sentry scrubs `latitude`/`longitude` from
query strings. Migration `phase_by_provider_locations.sql`:
`coach_profiles.latitude/longitude` + `chk_gyms_location` /
`chk_coach_profiles_location` (pair + range). Existing rows keep no
coordinates — nothing geocoded or guessed.

**Frontend.** `lib/location.ts` (framework-free store: idle / requesting /
granted / denied / unavailable / error; one request at a time; reuses a fix
< 60 s; refresh on screen open, app foreground, and every 2 min while visible;
no watchPosition; memory only; sends the position rounded to 3 dp ≈ 100 m) +
`lib/useCurrentLocation.ts` (one app-wide store). `isSettled`: a screen waits
for a position only when permission is already granted (bounded 10 s), else it
fetches the ordinary list at once and refetches once a position arrives.
`lib/mapMarkers.ts` derives pins from the exact list rows (list ↔ map one
dataset). `components/map/ProviderMap.tsx` (Explore; re-frames only when the
result set changes, never on pan/position refresh; auto-frame is un-animated —
Leaflet drops a view change made mid-animation; ResizeObserver →
invalidateSize) and `LocationPicker.tsx`. Explore: List | Map switch, marker
→ preview card → existing profile page; the map stays mounted through a
refetch. Home: "Gyms near you" / "nearest first" copy and km on cards when
located. EN + AR strings. iOS `NSLocationWhenInUseUsageDescription` added.

**Tests.** `GeoDistanceTest` (6), `LocationDiscoveryIT` (7: movement A→B for
gyms and coaches with stored coords unchanged, radius, unpinned last,
validation 400s ×14 per endpoint, owner-only pin writes, PATCH /gyms ignores
coordinates, gym-coach fallback), `SentryScrubbingTest` (+2),
`tests/location/*.test.ts` (16). Browser: a zz harness (deleted) drove the
real hook/map/picker under StrictMode with a stubbed GPS — 1 GPS call + 1
search on load, +1 each on a move, 0 on re-renders; filter removes the pin;
denied/timeout fall back to one plain search. Signed-in pages NOT seen.
`npm audit` reports 12 findings, all pre-existing (none from Leaflet).

**Sign-up pins (2026-09-30, owner: "add pin picker option").** Gym and coach
sign-up forms have an optional "Your spot on the map" pin (`SignupPinField`;
the map itself is now `components/map/PinMap.tsx`, controlled, shared with the
Profile's `LocationPicker`). Gym sign-up already accepted latitude/longitude;
`RegisterCoachRequest` gained them. Both go through `GeoPoint.ofNullable`
before anything is written, so a bad pin is a 400 with no account created.
A coach who picked a platform gym is told they'll be shown at that gym if they
skip it. `LocationDiscoveryIT` +2 (sign-up with / without / with a bad pin).
**Gender 500 fixed (2026-09-30, committed and pushed):** `RegistrationValidator`
accepted any case ("MALE") but `users.gender` is CHECKed lowercase, so an
accepted value failed at the insert. All sign-up paths now store
`RegistrationValidator.gender(...)` (trimmed, lowercase); a value other than
male/female is a 400 "Gender must be male or female." before anything is
written. `RegistrationGenderIT` (2). 496 unit / 581 IT green.

**Also fixed (test-only):** `ClassLifecycleIT.endedAgo` straddled midnight
between 00:00 and 03:00 (chk_class_schedules_time) — now clamps like
`startsIn`.

## 0.000000000000000 2026-09-26 (night) — Explore leaderboards (phase_bx) — committed and pushed (backend a9cb46b, frontend cc11183)

Owner brief "LEADERBOARDS": top 10 coaches and top 10 gyms on the client's
Explore, ranked by performance, hidden until 10 coaches each reach 10,000 EGP
of qualifying revenue; revenue never shown and never ranked on. Owner
decisions 2026-09-26: **qualifying revenue = credited earnings** (exactly the
coach's Earnings screen: own share of sessions + packages + classes, net of
the gym's cut and refunds, HELD money excluded unless the coach's share was
sent on its own); **performance window = last 90 days**; **one board per tab,
as a dropdown** the client opens if they want (Top 10 coaches on the Coaches
tab, Top 10 gyms on the Gyms tab, above the existing results, collapsed);
no reference image arrived — built FitLink-native. 0 specialist agents.

**Backend** (`leaderboard/`): `GET /api/explore/leaderboards` (ANY signed-in;
no parameters) → `{enabled, coaches[], gyms[]}`, each entry
`{rank, id, name, image}` and nothing else. `enabled:false` → both lists
empty, no count/threshold/"soon".
- **Gate:** `leaderboard_state` (phase_bx, one row id=1, `activated_at`). No
  row → one aggregate over `payments` (the three credited branches mirrored
  from `PaymentRepository.findCredited{Session,Package,Class}PaymentsByCoachIdSince`)
  counts coaches ≥ threshold; at ≥ 10 the row is inserted (`ON CONFLICT DO
  NOTHING`) and the ledger is never read again — **stays on permanently**
  (to switch off by hand: `DELETE FROM leaderboard_state`). Log line
  "Explore leaderboards switched on", no figures.
- **Score** (`LeaderboardScoring`, pure): six components each 0..1 — completed
  ÷ max among candidates, Bayesian rating (5 prior votes of 3.5★) ÷ 5, clients
  ÷ max, repeat clients ÷ clients, completed ÷ (completed + provider-cancelled),
  active weeks ÷ 13. Coach weights .25/.25/.15/.15/.10/.10, gym
  .25/.25/.20/.10/.10/.10. Tie-break: score (9 dp) → completion → rating →
  completed → lower id. Money is not an input (`Candidate` has no money field).
- **Coach activity** (90 days, FitLink only — external bookings excluded):
  completed bookings, completed places in classes the coach took, completed
  package visits; provider-cancelled = bookings `cancelled_by='COACH'`
  (bookings cannot hold 'GYM' — DB check). **Gym activity:** completed class
  places + membership entries (`qr_scan_events` VALID on a membership
  credential); provider-cancelled = class places cancelled by GYM or SYSTEM
  (no-coach cancellation). Only approved, unsuspended providers with ≥ 1
  completed thing are ranked.
- **Config:** `fitlink.leaderboard.*` (`LeaderboardProperties`) — activation
  revenue 10000, coach count 10, window 90, size 10, cache 900 s, rating prior,
  both weight sets. No admin UI for them (brief: none unless needed).
- **Cost:** 3 aggregate statements + one name/image read for the 10 winners;
  in-memory cache 15 min per instance (IT profile: 0). Rankings/activation can
  therefore lag up to 15 min.

**Frontend:** `api/leaderboards.ts`, `lib/leaderboard.ts` (profile path +
podium), `components/Leaderboard.tsx` (CollapsibleSection, trophy header,
#1–#3 gold/silver/bronze medal icons with sr-only "#n", round avatar via
VenueImage, name, chevron that flips in RTL; renders nothing for an empty
list), `pages/client/Explore.tsx` (one fetch on mount, failure = nothing).
Entries link to the existing `/client/coach/:id` and `/client/gym/:id`.
i18n `client.explore.leaderboard.*` EN/AR.

**Verified:** `LeaderboardScoringTest` 7 (top 10 of 100, identical → lower id
regardless of input order, tie-break order, each component matters, rating
smoothing, idle not ranked, bounded). `LeaderboardIT` 15: 9 coaches hidden
(+ response carries only enabled/coaches/gyms), 10 at exactly 10,000 on (and
equals `CoachEarningsService` total), 11+ on, 9,999.99 then +0.01 → on, HELD
not counted until coach share sent, stays on after payouts zeroed, 100
coaches → top 10 by id among equals, 100 gyms → 10, revenue flood doesn't
move ranking, coach cancellations cost a place, membership entries count /
refused scans don't, 90-day window + suspended + external excluded, response
keys exactly rank/id/name/image and no revenue/score/amount text, ids open
`/api/coaches/{id}` and `/api/gyms/{id}` 200, anonymous/bad token 401, every
role 200. Full `-Pit clean verify`: 488 unit / 570 IT green (1 skip: the accepted FL-20 probe). Frontend `tsc && vite build`, `npm test` 36/36
(new `tests/leaderboard`: links match the router's real client routes and
Explore's own cards), call surface 458 triples. Baseline re-dumped in place
(through phase_bx, 96 tables, loads clean); `build.yml` asserts 96. Component
rendered from a temporary harness (deleted): 375px, 10 entries, long name
truncation, medals, empty board renders nothing, click → `/client/coach/101`,
Arabic RTL + dark.
**Not seen signed in / live:** `deeebb` is not activated (it has nowhere near
10 coaches at 10,000), so real Explore looks exactly as before — which is the
intended pre-activation state. To see the boards locally:
`INSERT INTO leaderboard_state VALUES (1, now());` in `deeebb`, restart the
backend (or wait 15 min), open Explore as a client; delete the row after if
the owner wants the real gate back.

**Open / decisions for the owner:** weights and the rating prior are
reasonable defaults, not owner-tuned; no admin screen for them or for an
off-switch; ranks show Western digits in Arabic (`#٤` would need a
formatter); gym score ignores sessions of affiliated coaches (affiliation is
current-only, not historical).

---

## 0.00000000000000 2026-09-26 (evening) — home-page banners (phase_bw) — committed and pushed (backend 12052f3, frontend 0efea20)

Owner brief "FitLink banner management system", with one owner decision that
overrides the brief's Coach/Gym/Class categories: **banners are per home page —
client, coach and gym each have their own, nobody sees another role's.**

**Backend** (`banner/`): `banners` table (phase_bw, applied to `deeebb` and
`fitlink_it`), one row per banner, `audience` CLIENT|COACH|GYM, `display_order`
per audience, `status` ACTIVE|INACTIVE, optional `starts_at`/`ends_at` (Cairo
wall time), `destination_type` (`BannerDestination`, each belongs to one
audience; NONE = no button) + `destination_id` for COACH_PROFILE / GYM_PROFILE /
CLASS_DETAILS (no FK — three tables; checked on write, and a banner whose
coach/gym/class is no longer open to clients is hidden on read, batched one
query per kind). Image = base64 data URL in the row like hero slides / gym
covers (no object store; validated by `StoredDocumentPolicy` + must be
`data:image/`). **Delete is a real DELETE** (image goes with the row);
INACTIVE is the reversible one.
- `GET /api/banners/home` (ANY signed-in; audience = the session's role, admin
  gets `[]`) — only ACTIVE, inside the window, target open, by display_order.
- `/api/admin/banners` (admin only): GET `?audience=`, POST, PATCH `/{id}`
  (null image = keep), PATCH `/{id}/status`, POST `/reorder` (must list exactly
  that audience's ids, else 400 "reload"), DELETE `/{id}`, GET `/targets`
  (picker: approved + unsuspended coaches/gyms, upcoming active classes).
  Admin rows carry `visibility` LIVE|SCHEDULED|EXPIRED|INACTIVE|TARGET_UNAVAILABLE.

**Frontend:** `components/BannerCard.tsx` (card + carousel, shared by the three
homes and the admin preview — one implementation), `components/HomeBanners.tsx`
(renders nothing when empty or on error), `lib/bannerDestinations.ts` (the only
destination → route map), `pages/admin/Banners.tsx` (tabs per home page, list
with the real card as thumbnail, edit/activate/deactivate/↑↓/delete with a
"Delete permanently" ConfirmModal; form as a history-state sub-view with the
unsaved-changes guard, live preview, photo check 1.7–3.6 ratio ≥ 780px wide,
entity picker). Card: 2.6 : 1, type sized in `cqw` (container units) to the
reference screenshot's proportions; title 1 line + description 2 lines,
ellipsis. Placed under the greeting on client Home, above the scan card on
coach/gym Home. i18n `banners.*` (aria labels only — banner text is whatever
admin types, in one language).

**Verified:** `BannerIT` 12 (three audiences independent, response shape,
inactive/future/expired hidden, suspended target hidden, edit keeps / replaces
image, toggle, independent reorder + stale list refused, delete gone from DB
and APIs + 404 after, non-admin 403 on every write and list, all six client
destinations incl. class → gymId, validation incl. forged image signature 409).
Full `-Pit clean verify` 481 unit / 554 IT green (1 old skip). Frontend `tsc`,
`vite build`, `npm test` 33/33, call surface regenerated (457 triples, 8
role-conditional). Baseline re-dumped in place (`baseline_2026_09_26.sql`,
now through phase_bw, 95 tables, loads clean); `build.yml` asserts 95. Backend
booted on 8081 against `deeebb`: schema validates, new routes 401 anonymous.
Card rendered from the real component (temporary harness, deleted) at 390px,
320px, dark, RTL, 0/1/3 banners, long text, dot navigation.
**Signed-in check 2026-09-26 (owner's Chrome, admin on 127.0.0.1:5173, after an
IntelliJ restart):** created an English client banner (live preview matched the
reference), created an Arabic client banner (RTL fields + RTL preview, coach
picker → Ahmed Tamer, row "A coach's profile · Ahmed Tamer"), Deactivate →
Inactive and kept, Delete → "Delete permanently" dialog → row gone from
`deeebb`. **Left in `deeebb`: banner 1 "[Test] Home Coaching"** (CLIENT, EN,
live) for the owner to see on a client home, then delete. **Not seen signed
in:** ↑/↓ reorder, edit, the carousel on real client/coach/gym home pages, and
the Arabic switch swapping banners on a real home page (all covered by
BannerIT + the component harness).

**Language (owner, same evening):** the owner writes the Arabic banners
themselves. Every banner has `language` EN|AR (column added to phase_bw — it
was never committed, so the file was amended; it also carries an idempotent
`ADD COLUMN IF NOT EXISTS` for the local DBs that ran the first cut).
`GET /api/banners/home?lang=<i18n.language>` returns only that language
(`ar…` → AR, anything else → EN); `HomeBanners` refetches when the app's
language switches. Order is per audience AND language; reorder takes
`language`; changing a banner's language moves it to the end of the other
list. Admin → Banners has an English/Arabic switch under the home-page tabs,
a Language field in the form, and Arabic banners preview right-to-left.
`BannerIT` now 13 (language separation, `ar-EG`, per-language reorder, move
between languages, `FR` refused). Baseline re-dumped again (95 tables).

**Open / decisions for the owner:** in Arabic the text sits on the right, over the photo's usual
subject side (the photo is not mirrored); no drag-and-drop ordering (↑/↓
arrows); no auto-advance on the carousel.

## 0.0000000000000 2026-09-26 — WHOOP integration — OPEN, paused before any code

> **Superseded 2026-10-08 by phase_cg** (START HERE, newest block, and `WHOOP_ACTIVATION.md`). Decision 3 was
> changed by the owner: upcoming 1:1 sessions count too, sharing switch off by default. The rest below is history.

Owner brief "FITLINK — WHOOP INTEGRATION" (connect WHOOP → store recovery /
sleep / strain / HRV / RHR → FitLink readiness interpretation → coach view +
session planning). **No code, migration or config has been written.** Paused by
the owner while they do the manual WHOOP registration.

**Owner decisions (2026-09-26):**
1. Reversing the earlier "no wearables" decision (javadoc on
   `FitnessProviderType`) is **intended** — update that comment when WHOOP lands.
2. On disconnect, **delete** the client's stored WHOOP records (not kept).
3. A coach sees WHOOP data **only while they share a live package** with the
   client (same liveness rule as `PackageMessagingService.closedReason`), plus a
   client-side sharing switch. No 1:1-booking coaches. Admin sees connection
   health only, never the health numbers.

**Manual steps (owner) — status:**
- In progress: app at https://developer-dashboard.whoop.com (team → Create App).
  Scopes: `read:recovery read:cycles read:sleep read:workout read:profile offline`
  (`read:profile` only for the WHOOP user id that webhooks are keyed by; no
  `read:body_measurement`).
- **No domain needed yet.** Privacy-policy field: leave blank if it saves (only
  approval needs it); else a free hosted page (GitHub Pages / public Notion) —
  never a fake URL. The real policy is blocker B8.
- Redirect URL: try `http://localhost:8080/api/fitness/whoop/callback`; if the
  dashboard rejects http/localhost, use a stable free HTTPS tunnel (ngrok free
  static domain) `https://<name>.ngrok-free.app/api/fitness/whoop/callback`, and
  then set `fitlink.backend.base-url` in `application-local.properties` to that
  tunnel origin (must match exactly). **Ask the owner which URL was registered.**
- Webhook URL (optional at first, needs public HTTPS): `…/api/fitness/whoop/webhook`,
  model version **v2**.
- The owner pastes the keys themselves into gitignored
  `application-local.properties` as `fitlink.fitness.whoop.client-id` /
  `fitlink.fitness.whoop.client-secret` (Claude adds the empty lines; never
  handles the values). Prod: `WHOOP_CLIENT_ID` / `WHOOP_CLIENT_SECRET` (FL-09).
- Sandbox tier = max **10** connected WHOOP members until WHOOP approves
  (approval needs privacy-policy URL, one tested member, brand-guideline compliance).

**WHOOP facts (verified from developer.whoop.com, 2026-09-26):** auth
`https://api.prod.whoop.com/oauth/oauth2/auth`, token `…/oauth/oauth2/token`;
`state` ≥ 8 chars; refresh token only with `offline`; access token ~1 h;
**refresh tokens rotate** (old one dies on use — refresh must be serialized per
connection); revoke `DELETE /v2/user/access`. Data (v2): `/v2/recovery`,
`/v2/activity/sleep`, `/v2/cycle` (strain), `/v2/activity/workout`,
`/v2/user/profile/basic`; paging `limit` ≤ 25, `start`, `end`, `nextToken`.
429 on rate limit, no published numbers. Webhooks: events
`recovery|sleep|workout.updated|deleted`, body `{user_id, id, type, trace_id}`;
verify `X-WHOOP-Signature` = base64(HMAC-SHA256(client secret,
`X-WHOOP-Signature-Timestamp` + raw body)); answer 2xx within ~1 s, work async;
WHOOP retries 5× over ~1 h; dedupe on `trace_id`.

**Code plan (build on the existing `fitness` module, not a parallel system):**
1. `WHOOP` in `FitnessProviderType`, a `WhoopProvider` on
   `AbstractOAuth2FitnessProvider` (reuses `oauth_states`, encrypted tokens,
   `/api/fitness/{provider}/connect|callback|DELETE`); rotating-refresh handled
   under a row lock; disconnect revokes at WHOOP then deletes data (decision 2);
   refuses cleanly when keys are blank.
2. Migration: provider-neutral daily recovery / sleep / strain tables, UNIQUE
   (client, provider, external id) for idempotent upserts; sync cursor + status
   on the connection; webhook-event table for `trace_id` dedupe; nothing on
   `users`. Re-dump the CI baseline + raise the table count.
3. Sync: initial backfill, scheduled incremental, rate-limited manual refresh;
   429 / timeout / expired / partial handling.
4. Webhook endpoint: public, signature + timestamp window checked, deduped,
   fast 2xx then async fetch; handles `.deleted`.
5. Readiness engine: normalized daily readiness + guidance (rest / low /
   moderate / high / hard), thresholds in admin settings, decision-support
   wording only, never medical.
6. Coach access per decision 3, 404 for everyone else (RolePolicy +
   OwnershipGuard + service re-check, like messaging).
7. Notifications via `NotificationService`: client connected / authorization
   expired / repeated sync failure; no coach notifications for metric changes.
8. Frontend (en + ar): WHOOP card in client Profile (connect, status, last sync
   + freshness, disconnect, sharing switch, what is shared); client readiness
   dashboard with 7/14/30-day trends; coach client readiness panel; a readiness
   strip where the coach plans workouts (find that screen in `workout` first);
   follow WHOOP brand guidelines.
9. Tests: OAuth, tokens never in responses/logs, duplicates, webhook signature,
   incremental sync, disconnect, IDOR (other coach / other client / gym / admin).
10. Docs + this file + graphs. Agents: **one targeted Security review** (tokens,
    health data, public webhook, coach access); no others.
Build against a simulated WHOOP first; real data needs the owner's keys and a
real WHOOP account checked in the owner's Chrome.

---

## 0.000000000000 2026-09-26 — coach ↔ client package messaging (Feature 6) + live push — committed and pushed (1d4ba76 / 18e1052)

Owner brief "Feature 6: coach ↔ client package messaging". A client and the
coach of one package purchase can message each other; each message notifies the
other person through the existing notification system and the notification
opens that exact conversation. Not user-to-user chat: no conversation exists
without a `client_packages` row both are on. Agents: 1 (Security, targeted).

**Design (from the code, no new states):**
- `package_conversations` — one per (client package, coach); UNIQUE key makes
  `POST /api/client-packages/{id}/conversation` (get-or-create, `INSERT … ON
  CONFLICT DO NOTHING`) race-safe. Coach stored because `assignCoach` can
  reassign a package's coach at any time: the new coach gets a new thread, the
  old one turns read-only (`COACH_CHANGED`) for the old coach.
- `package_messages` — append-only, TEXT only (`message_type` column ready for
  later), sender = session user, `sender_role` CLIENT/COACH. Read state = one
  watermark per side on the conversation (unread = other side's messages above it).
- Writable only while the package is live — `PackageMessagingService.closedReason`:
  payment CONFIRMED, coach assigned, same coach, not expired (a full refund sets
  `expiresAt`, so refunded = ENDED), sessions left (stored `sessionsRemaining` >
  0), neither side suspended (→ 404 `COACH_/CLIENT_UNAVAILABLE`). History is
  always readable by the two participants; a conversation is only ever *created*
  while writable.
- Notifications: `notifications.ref_type/ref_id` added; `NotificationService.notify`
  overload with a ref. Message + conversation update + notification are one
  transaction. Sender never notified. Opening/reading a conversation marks its
  notifications read (`markReadForRef`); replying marks everything before it read.
- Auth: RolePolicy `/api/conversations/**` + `POST /api/client-packages/*/conversation`
  CLIENT_OR_COACH; OwnershipGuard `conversationId` → `conversationVisibleTo`;
  the service re-checks and 404s everyone else (other clients/coaches, the
  coach's gym, admin).
- Security review fixes: `MessageRateLimiter` (20/min, 300/h per sender, 429,
  in-memory like QrRateLimiter); message previews no longer logged by
  `NotificationServiceImpl`; truncation on code-point boundaries; control chars
  (NUL etc.) and bidi override/isolate marks stripped.
- Frontend: `api/conversations.ts`; shared screens `pages/messages/Inbox.tsx`,
  `Conversation.tsx` at `/client/messages[/:id]` and `/coach/messages[/:id]`
  (poll 10 s while visible, keyset "load earlier", closed-reason banner, text
  rendered as text); "Message {coach}" on My Packages (live packages); "Message"
  on the coach's Packages → clients list (`PackageClientsList onMessage`, the gym's
  copy has none); Messages in both Profile menus; the bell opens
  `ref_type=CONVERSATION` notifications at their thread. en + ar.

**Verified:** `PackageMessagingIT` 18 (both directions, no self-notify, notification
ref → right conversation, two packages → two threads, spoofed body ids ignored,
other client / other coach / gym / admin / anonymous refused, open race → one row,
validation incl. 2000/2001 and stripped NUL/bidi, read state + unrelated
notifications untouched, keyset paging, expired / admin full refund / used up /
unconfirmed / pending-assignment / coach reassigned / suspended coach, rate limit).
Full `-Pit clean verify`: 481 unit, 537 IT green (1 skip, pre-existing). Frontend
`tsc`, `vite build`, `npm test` 28/28, call surface regenerated (447 triples, 8
role-conditional — unchanged). Baseline re-dumped as `baseline_2026_09_26.sql`,
loaded into a scratch DB = 94 tables, schema equal to `fitlink_it` apart from
pg_dump's equivalent CHECK/partial-index reprints; `build.yml` asserts 94.
Migration applied to `deeebb` and `fitlink_it`.

**Signed-in check 2026-09-26 (owner's Chrome, client abdelrahmaneldeeb10 ↔ coach
Ahmed Tamer, package "Idempotency Check", conversation 1 — two "[Test]" messages
left in `deeebb`):** live push both ways (client → coach instant, coach →
client < 2 s, fallback poll is 30 s); "New message" toast + bell entry; tapping it
opens `/client/messages/1`; read state settles (both watermarks at the last
message, both notifications read); Message buttons only on live packages;
Arabic/RTL. Two fixes from it, frontend `00db87f`: own bubbles / send / unread
badge were white on light cyan in dark mode (now `bg-brand-fill text-on-fill`),
and English text in the Arabic UI lost its bracket order (message `dir="auto"`,
inbox preview `unicode-bidi: plaintext`). Trick for two roles at once: client on
`localhost:5173`, coach on `127.0.0.1:5173` — separate localStorage.

**Live push (owner, same day: "messages should arrive by live push at the
instant they're sent"):** `common/realtime/LiveEventHub` + `GET /api/events/stream`
(SSE via `SseEmitter`, RolePolicy ANY). One stream per device session, opened
with the bearer header — the app reads it with `fetch`, not EventSource, so the
token never goes in a URL. Events: `ready` (on every (re)connect → screens
re-sync over HTTP), `message` (each participant's own copy: recipient
`mine:false`, sender's other devices `mine:true`), `notification` (a nudge from
`NotificationServiceImpl.notify` — every notification in the app, not only
messages; the app then fetches its inbox). All published **after commit**
(`publishAfterCommit`; nothing on rollback, and a failed push can never fail the
request). `AuthSessionService.revoke` / `revokeAllForUser` close the device's /
user's streams (sign-out, sign-out everywhere, suspension, password change);
streams also end after 10 min and reconnect through auth; max 10 per user;
25 s heartbeat (runs on every instance, no SchedulerLock, by design).
`SecurityConfig` permits the ASYNC dispatch that finishes a stream;
`GlobalExceptionHandler` swallows `AsyncRequestNotUsableException` (device gone).
Frontend: `lib/sse.ts` (parser, tested), `lib/liveEvents.ts` (fetch stream,
backoff 1→30 s), `context/LiveEventsProvider.tsx`; NotificationsContext,
Inbox and Conversation subscribe; polls kept only as fallback (conversation
30 s). Coach reassignment confirmed by owner: old messages stay with the old
coach, never moved (already the design; `PackageMessagingIT.coachReassigned`).
Tests: `LiveEventsIT` 5 (both directions delivered < 2 s, sender's other device
gets its copy and no notification, strangers hear nothing, refused send pushes
nothing, sign-out ends that device's stream only, suspension ends the rest);
frontend `tests/live/sse.test.ts` 5 (every split point, CRLF, heartbeats). Full
`-Pit clean verify`: 481 unit, 542 IT green (1 pre-existing skip); frontend
tsc, build, 33/33.

**Known limits:** live push is **per instance** (in-memory; a second backend
instance needs Postgres LISTEN/NOTIFY or Redis behind `LiveEventHub.publish` —
apps still re-sync on reconnect and by the slow poll); a production reverse
proxy must not buffer `/api/events/stream` (the endpoint sends
`X-Accel-Buffering: no` for nginx; FL-09); rate limit is per instance; no admin
moderation of messages; `assignCoach` has no pending-only guard (pre-existing;
messaging copes with it).

---

## 0.00000000000 2026-09-26 — Token purchase + provider revenue audit — committed and pushed 2026-09-26

Owner brief "Token purchase + Token revenue settlement — audit and gap-fix".
Audited the running flow end to end (0 specialists: read-only admin fields on
an admin-only DTO, no money moved by the change).

**Found already in place (verified, not rebuilt):** server-side Token packages
+ admin CRUD; gateway-first purchase (PENDING → `verifyPayment` or signed
webhook → one PENDING→PAID claim credits once; `uq_tt_purchase_once`); PURCHASE /
PAYMENT / REFUND / ADMIN_CREDIT / ADMIN_DEBIT / ADJUSTMENT ledger, append-only,
balance/sign CHECKs; all four checkouts price server-side and take Tokens last in
the purchase's transaction (`uq_tt_payment_once`, wallet row lock). **Provider
revenue = the existing held payment:** a Token purchase records the same HELD
`payments` row / membership fee and coach/gym split as card (EGP — owner rule
2026-09-25: providers are paid money, not Tokens), which is the coach's/gym's
pending balance (`/payouts/waiting`) and is settled by the existing admin Send
money (per-share claim + unique COACH_/GYM_PAYOUT index, hold, override,
`payout_events` history). Refunds go through `reverseSplit`, so a full Token
refund takes the row off the queue.

**Gaps fixed:**
- The payout queue could not tell a Token-paid purchase from a card one, nor
  total pending per provider. `PayoutResponse` gained `coachProfileId`, `gymId`,
  `tokensPaid`, `tokensRefunded` (one `TokenTransactionRepository.findSpendsAndRefunds`
  query per kind — no N+1; null fields are omitted from the JSON). Admin → QR
  codes → Send money: "paid with N Tokens (M returned)" on each row, a Card /
  Tokens filter, and "Pending by coach and gym" (unsent shares per payee, by id;
  tap filters to that payee).
- Tests: `TokenCurrencyIT` +4 (`ProviderRevenue`: coach pending → admin settles
  once, 403 for client/coach, ledger + payout_events; gym class attribution and
  a card row without Tokens; membership row; full refund removes the pending row).

**Still NOT implemented (owner):** real Paymob (only `MockPaymentProvider`;
B2 — needs a merchant account + sandbox keys); reversing a payout already sent
(open since 2026-09-25). Providers' pending balance is EGP by design.

**Verified:** TokenCurrencyIT 31, PayoutOverrideIT 29, QrPayoutIT 23,
ClientCancellationRefundIT 6 green; unit 481; frontend tsc, vite build, 28/28;
panel seen in the owner's Chrome (dev backend was still on the old build, so
the Tokens chip needs a backend restart to show).

---

## 0.0000000000 2026-09-25 — FitLink Tokens, and cash removed — committed and pushed 2026-09-25 (backend then frontend; see `git log`)

Owner brief "Token currency + Visa-only payments". A client now pays for a
session, class place, package or membership **by card or with FitLink Tokens —
nothing else**. Cash is gone from the active app (refused by the server, not
just hidden) and **My Credit is no longer a way to pay** (the EGP balance stays:
refunds of card purchases land there, it can be paid out, debts are paid off
there). Migration **`phase_bu_tokens.sql`** — applied to `deeebb` and
`fitlink_it`; CI baseline re-dumped (see below).

**Owner decisions this session** (memory `project_fitlink_tokens`):
1. **Token cost = EGP price (after promo) rounded UP to whole Tokens.** The
   client overpays up to one Token; FitLink keeps the difference. Coach/gym
   split is on the EGP price exactly as for card.
2. **A Token's value is locked when it is bought.** Every purchase / admin
   grant is a lot at the Token value then in force; spending takes the oldest
   lots first until the Tokens taken are worth ≥ the price. Changing the value
   only affects Tokens bought afterwards. A package priced under
   `tokens × value` is a discount FitLink absorbs (lots carry the value, not
   the price paid).
3. **Token credit alongside EGP credit**: refunds of a Token purchase come back
   as Tokens, refunds of a card purchase as EGP My Credit — never mixed.
4. **No cash-out, no expiry.** Only admin can remove Tokens (with a reason).

**What was built.**
- `token` package: `TokenWalletService` (the only thing that moves Tokens:
  wallet row lock → lots read as projections → conditional UPDATEs; spend,
  value-based refund, purchase credit, admin adjust), `TokenPurchaseService`
  (gateway-first card checkout: PENDING until the server confirms with the
  provider — `POST …/purchases/{id}/confirm` calls `verifyPayment`, or the
  signed webhook — then one PENDING→PAID claim credits once), `TokenCheckout`
  (called LAST in each purchase path for method TOKENS, same transaction, so a
  shortfall rolls the purchase back — entitlement code untouched),
  `ClientRefunds` (all 16 client refund sites now route through it; Tokens vs
  EGP decided from the Token ledger), `TokenSettingsService`,
  `TokenAccountService`.
- Endpoints: `GET /api/tokens/store`; client `GET /api/clients/{id}/tokens`,
  `…/tokens/transactions`, `…/tokens/quote?amountEgp=`, `POST …/tokens/purchases`,
  `POST …/tokens/purchases/{pid}/confirm`, `GET …/tokens/purchases/{pid}` —
  **CLIENT only** (a coach who serves the client can read most client data,
  not the wallet); admin `/api/admin/tokens/{settings,packages,clients,
  clients/{id},clients/{id}/adjustments,transactions}`. Idempotency-Key guard
  added to the purchase and adjustment POSTs.
- 409 `INSUFFICIENT_TOKENS` carries `required / available / missing`.
- Refund math (`TokenWalletService.refund`): cumulative; FitLink keeps the
  fewest spent Tokens (oldest first) still worth the EGP it keeps, the rest go
  back into the lots they came from. 5 Tokens (@100) for a 500 session, late
  cancel (50%): keeps 3, returns 2. 100% returns all.
- Financial ledger: `TOKEN_PURCHASE` rows (source `TOKENS`) for card sales of
  Tokens; a Token-paid purchase is an ordinary `CLIENT_PAYMENT` with method
  `TOKENS`. Admin → Finance shows Token sales and Tokens outstanding.
- **Cash removed**: `CashPaymentController/Service/AutoConfirmScheduler`,
  `PendingCashPaymentResponse`, `StaleCashPurchaseSweeper`, package/membership
  confirm/reject/pending endpoints, QR `CONFIRM_CASH` settlement, unpaid-cash
  penalties, the reschedule cash guard. `PaymentMethod.from("CASH")` → 400;
  `useCredit=true` → 400. Enum values `CASH`/`CREDIT` and `CONFIRM_CASH` stay
  only so historical rows load. phase_bu rejects any pending cash package /
  membership (none existed).
- Frontend: Token wallet page `/client/tokens` (balance, store, history,
  handles the card form's return `?purchase=`), Tokens option on all four
  checkouts (ConfirmBooking, ClassPay, PackagePay, GymDetail dialogs) with
  `TokenCheckoutSummary` (cost / balance / after, or missing + Buy Tokens),
  admin `/admin/tokens` (value, packages, client wallets, adjustments with
  reason, ledger). Every cash screen, queue, option and string removed; My
  Credit no longer offered at checkout. en + ar.

**Security review (1 specialist) — findings acted on:**
- HIGH: the mock gateway approves any charge, so Tokens were free. Now
  `fitlink.payments.allow-simulated` (true in application.properties for dev,
  false in application-prod.properties) gates Token purchases when the
  provider is not configured, and `ProductionSafetyCheck` refuses to boot prod
  with it on. **Card payments everywhere else are still simulated (B2).**
- MEDIUM: dispute `redeem` (and `resolve`) now lock the dispute row — a double
  tap paid twice (EGP) / a partial Token refund twice. Race test mutation-checked.
- LOW, documented not changed: the coach-penalty compensation for a missing
  online plan stays EGP (coach money, not a refund of the purchase).

**Tests:** 481 unit; ITs: new `TokenCurrencyIT` (27: wallet privacy, purchase
once / webhook replay / 8-way confirm race / wrong amount / unsigned, all four
Token checkouts, identical package + membership entitlements Visa vs Tokens,
insufficient → nothing booked, spend race, locked value, refunds (coach cancel,
admin refund once, card stays EGP, membership Send to client), admin adjust
rules + authorisation, DB guards), `TokenPurchaseGatewayTest`, safety-check
case. Cash tests replaced by refusal tests; credit-paid tests moved to Tokens /
card; debt tests now write the penalty directly (no cash source of debt left).
Frontend tsc, vite build, 28/28, call surface regenerated (435 triples).
Backend booted on 8081 against `deeebb` (schema validates), Token routes 401
unauthenticated. **Not seen signed in** — owner: Token wallet + buying (dev
mock), paying with Tokens on each checkout incl. the shortfall state, admin
Tokens page, Arabic.

**STATE WHEN THE SESSION ENDED (2026-09-25 ~23:15) — resume here:**
- **Superseded ~23:45: committed and pushed, both repos.** Open follow-up: Arabic not yet *seen* signed in on the client Token screens (strings verified complete).
- (Was) everything above written, in the working tree of BOTH repos, uncommitted.
- Last full backend run: **515 tests, 2 failures, both pre-existing time-of-day
  flakes** (`ClassLifecycleIT.wholeLifecycle` after ~22:30,
  `GymCancelAfterLateCancelIT.otherParticipantRefundsTheHalfOnDeactivation`
  after 23:00 — its startsInAnHour/startsTomorrow helpers collapse onto the same
  date). Re-run in daytime to confirm green. Unit: 481 green after the last
  cleanup (unused EarningsCreditService/CreditNotifier fields + imports removed
  from 9 services).
- Frontend: `tsc` clean, `vite build` OK, `npm test` 28/28, call surface
  regenerated (`frontend-call-surface.json`, FrontendCallSurfaceTest green).
- CI baseline `baseline_2026_09_25.sql` **re-dumped through phase_bu (92
  tables, header updated)**. **Items 1–3 below DONE 2026-09-25 (next session):
  build.yml asserts 92; baseline loaded into a scratch DB = 92 tables, columns
  and indexes identical to `fitlink_it`, scratch DB dropped; both graphs
  updated + merged (9775 nodes). Item 4 DONE too: full `-Pit verify` at 23:16 =
  515 IT, only the two time-of-day failures (unit all green); both test helpers
  then fixed (`GymCancelAfterLateCancelIT.startsTomorrow` = class_date + 1;
  `ClassLifecycleIT.startsIn` clips to 00:00 / 23:59:59 instead of shifting 3 h
  back) and re-run green at 23:21, inside the old failure window. Trap: if
  IntelliJ is open and compiling into `target/`, a Maven run can die with
  `ClassNotFoundException` for app classes — `clean verify` again. PRODUCTION_
  READINESS_REPORT B2 updated (cash-only option gone). Still open: 5 only.**
  **Signed-in checks 2026-09-25 ~23:40:** owner checked the client side. Claude
  ran admin in the owner's Chrome on the test client "Delivery Verify Client"
  (it now holds 3 admin-granted Tokens: +5, −2): over-removal refused, grant,
  removal, value 100→120 (held Tokens keep EGP 100 value, store shows
  "worth 1200 today") and back to 100, hide/re-show a package (store API
  follows), Admin → Finance shows Token sales + Tokens held. **Fix:** admin
  Tokens adjustment errors went to the page-top banner, out of sight — now
  shown at the form, and removal above the balance is caught before the
  confirm (`pages/admin/Tokens.tsx`). ar has every Token key (58, no English
  left). Arabic not yet *seen* on the client screens (needs a client sign-in).
  Original list:
  1. `.github/workflows/build.yml` — raise the table-count assertion and its
     comment from **85 to 92** (two spots, ~lines 83–85).
  2. Load the new baseline into a scratch DB (`createdb -p 5434
     fitlink_baseline_check`, `psql -f`), confirm 92 tables and a clean
     schema diff vs `fitlink_it`, then drop it.
  3. `graphify update` both repos + `merge-graphs` (see CLAUDE.md).
  4. Daytime full run: `./mvnw -o -Pit verify` (JDK 21) — expect green.
  5. Owner signed-in check (list above), then commit + push backend first,
     frontend second (account abdelrahman-eldeeb; build.yml change needs the
     token's `workflow` scope — present).
- Docs already updated: SCHEMA.md (Token tables section), PROJECT_ARCHITECTURE.md
  (money/Tokens, jobs table), memory `project_fitlink_tokens` + credit-balance
  correction. PRODUCTION_READINESS_REPORT.md **not** updated (B2 note: Token
  purchases are refused in prod until a real gateway; card elsewhere still
  simulated).

**Known limits / follow-ups:**
- A reschedule into a dearer format is still paid by card only (the gap is
  a price bump, not a payment — pre-existing); a cheaper one refunds Tokens.
- `ClassLifecycleIT.wholeLifecycle` fails between ~22:30 and midnight: its
  `startsIn` helper moves the class 3 h back to stay on one day, which puts it
  in the past (pre-existing, time-of-day).
- A dev token_settings/token_packages seed is in phase_bu only; a fresh DB from
  the baseline has no store packages until admin adds them (value falls back
  to 100).

---

## 0.000000000 2026-09-25 — admin payout control: hold, override, Send to client — committed and pushed (42d4c4d / 0787caa)

Owner brief "additional payout control & admin manual override", on top of
§0.00000000. **Eligible ≠ sent**, and **timing is admin's, the amount never is.**
Owner answers this session (memory `project_fitlink_payout_rules_2026_09_25`):
no-show / admin-cancelled bookings and class places **are sendable too, reason
optional** ("admin can do whatever they want" — reverses the 2026-09-23 "refund
only" rule); Send to client is capped at **what FitLink still holds**; payout
**reversal is not built** (open item).

- **Normal workflow unchanged:** bookings/classes normally sent once COMPLETED,
  packages/memberships payable on payment. Every queue row now says whether
  sending now is an **override** (`overrideNeeded`: booking/class not COMPLETED
  and not a late-cancel fee). Override sends are allowed at any stage,
  **optional reason**, and recorded as `override_payout = true`. They touch
  nothing else — no status, attendance, scan, package session, points.
- **Hold / release** per share (`/api/admin/payouts/payments/{id}/hold|release-hold?share=`,
  `/memberships/{id}/hold|release-hold`), optional reason. Columns
  `payments.{coach,gym}_payout_held_{at,by}` / `_hold_reason`,
  `client_memberships.payout_held_*`. The share claims in `PaymentRepository` /
  `ClientMembershipRepository.claimForRelease` also require "not on hold", so a
  hold is enforced in SQL as well as by the service. Send ALL skips held shares;
  Send COACH/GYM on a held share is 409. New share/row status **ON_HOLD**
  (outranks PAYEE_SUSPENDED); payees see "Held by admin for review", no reason.
- **Send to client** (`/payments/{id}/send-to-client`, `/memberships/{id}/send-to-client`,
  body `{amount, reason}` — reason required): up to the unsent shares, out of
  admin credit, split in proportion across them
  (`PaymentServiceImpl.refundHeldPortion`); never touches a share already sent.
  Emptying it makes the payment REFUNDED (nothing was sent) or RELEASED (one
  share was). Memberships: `client_memberships.admin_refunded_amount`; the gym is
  sent the rest, and **a later dispute refunds a % of price − admin_refunded**
  (DisputeServiceImpl now locks the membership — the security review's HIGH:
  without it, Send to client + dispute refunded the same money twice).
  GymRevenueService nets it out of membership revenue. Status stays as it was:
  a fully refunded upcoming booking or active membership is still usable —
  admin's call.
- **Recipient guard:** a Send refuses a share with no recipient (coach gone, or
  coach no longer with a gym for a gym share) instead of debiting admin credit
  into nobody. Suspended payees and classes taken off a suspended coach still
  refuse, as before.
- **payout_events** (phase_bt): append-only (trigger refuses UPDATE/DELETE), one
  row per hold / release / send / send-to-client with admin, source, recipient,
  amount, previous→new state, source status, reason, payment ref and the ledger
  row's PO-/RF- reference. Written by `PayoutEventService` (MANDATORY tx).
  `GET /api/admin/payouts/events?action=&source=&override=&paymentId=&membershipId=`.
  Only admin payout actions — cancellation / dispute / Admin → Bookings refunds
  are in `financial_transactions`, not here.
- Every action locks the payment (`findByIdForUpdate`) or membership (new
  `ClientMembershipRepository.findByIdForUpdate`) first.
- **Admin UI:** QR codes → Send money is now `AdminPayoutsPanel.tsx`: status
  filters (eligible / early / on hold / suspended / partly sent), source filter,
  search, per-share Send / "Pay now" / Hold / Release, Send to client, per-row
  history, and a History view with filters.

**Follow-up the same day (owner: "refunded things cannot stay usable, add
processing and failed"):**
- **A full refund ends the entitlement** (`RefundClosureService`, MANDATORY tx):
  when the client has all their money back — Send to client leaves the payment
  REFUNDED, a membership's fee reaches 0, or a **100% dispute refund** — a live
  booking / class place is cancelled through AdminBookingService /
  AdminClassRegistrationService's own admin cancel (slot freed, both told,
  history row, no strike); a package or membership **expires now** (every
  usability check reads expiry) and its live bookings/class places are
  cancelled. COMPLETED / NO_SHOW / CANCELLED are left alone; a partial refund
  changes nothing. Send to client locks the booking / class place **before**
  the payment (same order as the cancel paths), reading only their ids first.
- **PROCESSING / FAILED:** every send (coach, gym, client) is an attempt — a
  PROCESSING event committed on its own (`PayoutEventService.recordAlone`,
  REQUIRES_NEW) before money moves; SENT in the money's transaction; on any
  exception the money rolls back and a FAILED event with `failure_reason` is
  committed on its own. Refusals before the attempt (bad amount, on hold,
  already sent) write nothing. Share status: PROCESSING (fresh, not sendable),
  FAILED (last attempt failed or a PROCESSING older than 2 min — sendable,
  "Retry"). Row carries `coachPayoutError` / `gymPayoutError`; history filters
  by `state`. Queue loads attempts in one query per kind (no N+1).
- **Bug caught by the race test and fixed:** loading the Payment before its
  `findByIdForUpdate` let Hibernate hand back the cached, stale copy, so a
  refund racing a send refunded a share already sent. Never load an entity
  before its FOR UPDATE read in the same transaction.

**Migration `phase_bt_payout_holds.sql`** — applied to `deeebb` and
`fitlink_it`. CI baseline `baseline_2026_09_25.sql` re-dumped through phase_bt
(85 tables; loaded into a scratch DB and matched the dev schema column for
column); `build.yml` asserts ≥ 85.

**Tests:** `PayoutOverrideIT` now 29 (+ full refund cancels booking / not a
completed one / ends package / ends membership / 100% dispute cancels booking,
FAILED via an injected ledger failure then retry, PROCESSING and stale
PROCESSING, state filter). Originally 21: every lifecycle stage incl. NO_SHOW,
booking/class untouched, hold→send gym→release→send coach for booking/package/
membership, sessions and points untouched, Send to client caps and proportions,
races send×6, hold vs send, send vs send-to-client, 403/401, history filters,
append-only trigger, one obligation per payment); `QrPayoutIT` +1 (dispute after
Send to client), admin-cancelled test flipped; `BookingLifecycleIT` /
`ClassLifecycleIT` no-show assertions moved to the new rule.
**IT infra:** `IntegrationTestBase` now shares ONE `HttpClient` — a client per
request leaked a selector thread each, and the suite had reached macOS's
native-thread limit (`pthread_create EAGAIN`, fork killed mid-run). Use
`httpGet(path, token)` for new GETs.
**Not seen signed in** — owner: Admin → QR codes → Send money (filters, Hold,
Release, Pay now, Send to client, History), coach/gym "Held by admin for review".

---

## 0.00000000 2026-09-25 — payouts, the financial ledger, package sessions at completion — committed and pushed (897b327 / bf98654)

Owner brief "bookings, classes, packages, memberships, payouts & loyalty".
Most of it already existed (lifecycle, QR, admin Send money, split, points);
this is the gap. **Owner decisions taken this session** (memory
`project_fitlink_payout_rules_2026_09_25`):
1. **No scan gate on Send money.** Bookings/classes: admin sends whenever they
   judge it due ("just manually follows state procedure"); each queue row now
   carries `sourceStatus` (lifecycle / ACTIVE-EXPIRED) and `payoutModel`
   (`ADMIN_DECIDES` | `ON_PAYMENT`). Packages/memberships: payable the moment
   they are paid. Admin-cancelled / no-show bookings are still never sent
   (refund from Bookings) — kept from 2026-09-23.
2. **Coach and gym shares are sent separately**: `POST
   /api/admin/payouts/payments/{id}/send?share=COACH|GYM|ALL`.
3. **A session-count package loses a session when a scanned session is
   COMPLETED** — not at booking, not at the scan (reverses 2026-09-12).
   `bookings.package_session_used_at`, set by one conditional UPDATE
   (`BookingRepository.claimPackageSession`) in
   `ClientPackageService.takeSessionForCompletedBooking` — from the coach's
   completion, admin's `/complete`, and admin toggling to COMPLETED; admin
   reopening a completed booking hands it back (`returnSessionIfTaken`).
   `returnSessionIfScanned` is gone; every "was the code USED?" proxy for
   "was a session taken?" now reads the column. No-show forfeit and the
   late-cancel CONSUME are unchanged.
4. **Walk-in package-pass scans are pending visits** (`package_visits`): the
   scan records attendance + points and takes nothing; on a session-count
   package the visit holds a session until the package's coach completes it
   (−1) or says it didn't happen. `PackageVisitService`,
   `/api/coaches/{id}/package-visits/pending|{visitId}/complete|cancel`.
   Coach UI: "Package visits to complete" on Bookings. Reservation =
   live bookings + pending visits (`ClientPackageService.reservedSessions`).

**Financial ledger (`financial_transactions`, phase_br).** One row per money
movement — CLIENT_PAYMENT, COACH_PAYOUT, GYM_PAYOUT, CLIENT_REFUND — with the
source (booking / class place / package / membership + payment), parties,
split, the admin who initiated it (from the security context), its own
reference (PAY-/PO-/RF-) and the provider reference. Written only by
`FinancialLedgerService` (`Propagation.MANDATORY`, so never without its
balance move) from `PaymentServiceImpl` record*/share release/`reverseSplit`,
`ClientMembershipServiceImpl` purchase/confirm, the membership Send and the
membership dispute refund. **Unique partial indexes refuse a second
COACH_PAYOUT / GYM_PAYOUT / CLIENT_PAYMENT per payment (and per membership)**
— the database's own guard behind the existing claim UPDATEs. Refunds are not
unique (partials are legitimate); `reverseSplit`'s caps + row lock stop
over-refunding. The obligation is still the payment's split columns, not a
table. Backfilled existing payments/memberships.

**Admin → Finance** (`/admin/finance`, `AdminFinanceController`
`/api/admin/finance/**`): totals, ledger with type/source/date/search filters
and paging, per-source trail, package purchases (type, validity, sessions
bought/used/left/held, split, each share's payout status, visits, points) and
membership purchases. Admin → QR codes → Send money has Send to coach / Send to
gym / Both.

**Other:** loyalty values are properties `fitlink.loyalty.points.*` (defaults
unchanged: 5/5/10/25/10); awards return what they gave; the first-scan purchase
points no longer depend on the payment being HELD (admin may have sent it).
`ClientPackageResponse` gained `sessionsPurchased/Used/Reserved/Left`
(`sessionsRemaining` still = left to book). Client: My Packages → Show usage
(`/api/clients/{id}/packages/{cpId}/usage`). Payee "Waiting to be paid out"
copy updated. **Memberships stay 100% the gym's** — a coach-bound tier has no
configured coach share, so none was invented (open owner question).

**Migrations `phase_br_financial_transactions.sql`,
`phase_bs_package_session_at_completion.sql`** — applied to `deeebb` and
`fitlink_it`. phase_bs stamps already-scanned package bookings as used so the
old scan-took-it sessions are not taken twice.

**Tests:** 480 unit / 461 IT green (1 old skip). New `FinancialModelIT` (7);
`PackageSessionReservationIT` rewritten (23: brief's 10→10→10→9 example,
double completion, a 4-way race, admin reopen/re-complete, cancel, no-show,
walk-in visits incl. auth, usage); `QrPayoutIT` gate tests replaced by
no-gate / per-share / DB-duplicate / admin-cancelled tests;
`QrPackageSettlementTest`, `MissingPlanSessionReturnTest`,
`SuspendedPackageWorkCarriesOnIT` moved to the new rule. Frontend tsc, vite
build, 28/28, call surface regenerated (435 triples). Backend booted on 8081
against `deeebb` (schema validates), new routes 401 unauthenticated.
**Not seen signed in** — owner: Admin → Finance, Send to coach/gym, coach
"Package visits to complete", client Show usage.

**CI baseline regenerated (fixed the same day):** CI's integration job loaded
only `baseline_2026_08_30.sql` (hand-patched to phase_bn), so CI IT could not
match the entities. Replaced by `baseline_2026_09_25.sql`, a straight
`pg_dump --schema-only --no-owner --no-privileges` of `fitlink_it` through
phase_bs (84 tables; `\restrict` lines stripped); `build.yml` loads it and
asserts ≥ 84 tables. The old file is deleted; live doc pointers moved.
Verified in a throwaway PG 18 cluster loaded exactly as CI does: 480 unit /
461 IT green (1 old skip).

## 0.0000000 2026-09-24 — external bookings, committed and pushed

Owner asked for "External Booking": a coach (session slot) or gym (class) holds
a place for someone who booked with them directly, by **name + phone only**.
It occupies one place and gets **nothing else** — no account, payment, QR,
package, membership, credit, promo, points or notification.

**Design: the same tables, not a second system.** An external booking is a row
in `bookings` (coach slot) or `class_registrations` (gym class) with
`booking_source = 'EXTERNAL'`, `client_profile_id NULL`,
`external_client_name/phone`, `payment_confirmation_status = 'NOT_APPLICABLE'`,
no payment method/package/membership, price 0. So occupancy has one source:
`SlotCapacityService` (slots) and `class_schedules.available_slots` (classes)
count it with no change. `client_type` is not stored — the API derives
`clientType` from `bookingSource`. **Migration `phase_bq_external_bookings.sql`**
(client FK nullable, `payment_confirmation_status` widened to varchar(20),
shape CHECKs that keep FitLink and external rows apart) — applied to `deeebb`
and `fitlink_it`.
- **API.** Coach: `POST /api/coaches/{id}/external-bookings` {availabilitySlotId,
  clientName, clientPhone}, `PATCH …/external-bookings/{bookingId}` (name/phone);
  cancel = the existing `PATCH /api/bookings/{id}/coach-cancel`, which for an
  external booking skips window, fee, refund, strike, promo. Gym:
  `POST/PATCH /api/gyms/{gymId}/classes/{classId}/external-registrations[/{id}]`,
  `PATCH …/{id}/cancel`. Phone = `RegistrationValidator.PHONE_REGEX`. Coach-only
  / gym-only through the existing OwnershipGuard + RolePolicy; services 404 a
  slot/class/place that isn't the caller's.
- **Concurrency.** Session: the slot row lock (`findByIdForUpdate`) FitLink
  bookings already take. Class: `ClassRegistrationServiceImpl.register` now locks
  the class row too (it was an unlocked read-then-write of `available_slots`).
- **Isolation.** Every path that iterates bookings/places was audited:
  reminders, coach stats, platform metrics, gym reports filter to FITLINK; the
  coach/gym suspension cascades skip externals (a suspension leaves the coach's
  own arrangements alone); class deactivation / no-coach cancellation / gym
  suspension close external places with no money or messages; client cancel,
  reschedule, workout plans, session notes, health notes, ratings, disputes,
  cash confirm refuse externals; admin no-show gives no strike, admin refund
  refuses. **Externals are never ATTENDED or COMPLETED** (owner, 2026-09-24:
  completion clears money for admin to send, and FitLink holds none) — coach
  and admin refuse both, the admin toggles hide them, the coach's end-of-session
  prompt skips them. They stay live (ACTIVE once started) until cancelled. The
  coach suspension cascade leaving externals alone is confirmed by the owner.
- **UI.** Coach Availability now lists full slots too (`/availability/all`),
  shows "Capacity · Occupied · Available" and **+ Add external booking**; coach
  Bookings marks External, shows "Payment: Not applicable", Edit / Cancel
  external booking (any time), no plan/reschedule. Gym Classes: capacity line,
  **+ Add external booking**, External badge + Edit/Cancel on the roster. Admin
  Bookings: External badge, source/client type/payment line, typed phone,
  search by typed name/phone. en + ar strings under `external.*`.
- **Tests:** `ExternalBookingIT` (20: the owner's 16 scenarios + validation,
  editing, admin, deactivation, a FitLink-vs-external race for the last seat and
  last class place). 479 unit / 446 IT green (2 skips: the old probe, and a
  clock guard in `ClassWithoutCoachCancelledIT` near midnight). Frontend tsc,
  build, 28/28, call surface regenerated.
- **Seen signed in 2026-09-24** (owner's Chrome, `localhost:5173`, 8080
  restarted): coach Ahmed Tamer added / edited / cancelled an external booking
  (slot 480, booking #22: 0/5 → 1/5 → 0/5, no payment/QR/notification/strike);
  gym Gold's Gym (id 7) added / cancelled external places on test class #17,
  then deactivated it (its external place closed, nobody told); admin saw both
  with the External badge, "Payment: Not applicable", no Attended/Completed.
  Fixed on the way (frontend b1703fc, 84d4c77, cf90147): the add/edit dialog sat
  under the tab bar (now centred, z-[60]); the gym roster's actions wrapped; the
  admin copy spoke of a client and a refund for external rows. Then, app-wide:
  every `Dialog` now sets z-index 55 (above the nav's z-50, below the toast's
  z-[60]) and a bottom sheet's card is capped at 430px — all 19 older sheets
  had the nav over their buttons. Test data left in `deeebb`: booking #22, class #17
  (inactive) with places #16/#17, and Patrick Jane's "New class assigned"
  notification from the auto-assign.

## 0.000000 2026-09-24 — classes on the same lifecycle, NOT committed

Owner: "extend to classes too, the exact same rules". Class places
(`class_registrations`) now follow §0.00000:
- **Stored status:** REGISTERED (live) / COMPLETED / CANCELLED / NO_SHOW / FULL.
  The old stored `ATTENDED` meant "done" and was set by the coach (start → end+30
  window), the gym (after the end), the client rating the class, and
  `ClassAttendanceAutoCompletionScheduler` (end+30, **deleted**). `phase_bp`
  turns those rows into COMPLETED; every reader of ATTENDED (ratings, the gym's
  access to the client, reports, disputes) now reads COMPLETED.
- **Lifecycle** (`BookingLifecycleStatus.of(ClassRegistration)`): UPCOMING before
  the class start, ACTIVE after, ATTENDED once the place's QR is scanned
  (`attended_at`, set in `QrSettlementService.settleClass` under the row lock),
  COMPLETED when the class's coach presses Mark as completed — only from
  ATTENDED, no time window, a repeat press is a no-op. A class **with no coach**
  is completed by its gym (per place or "complete all attended"); the gym can't
  complete a class that has a coach. The client never completes (the old
  "rating confirms attendance" is gone — a class is rated once COMPLETED).
  `PATCH .../registrations/{id}/attend` keeps its path, now means complete.
- **Visibility:** the client's class list and the class roster (coach + gym)
  carry `lifecycleStatus` and leave out CANCELLED / NO_SHOW / FULL.
- **Admin:** Admin → Bookings has a Sessions / Classes switch;
  `AdminClassRegistrationService` (`/api/admin/class-registrations`) mirrors the
  session one — any status to any status, cancel gives the place back to the
  class (restore takes one if free), no-show = the same client strike counter,
  one manual refund (`refundPortionOfClassPayment`), history in
  `booking_status_changes.class_registration_id`. Held money on an admin-closed
  place is out of Send money.
- **Same cash bug as sessions, fixed:** a cancelled cash class place stayed
  PENDING and the auto-confirm sweep credited the gym for cash that never came.
- Other cancel paths stamp `cancelled_by` (client CLIENT, gym deactivation GYM,
  no-coach job / suspension / cash rejection SYSTEM).
- **Migration `phase_bp_class_lifecycle.sql`** — applied to `deeebb` and
  `fitlink_it`.
- **Tests:** `ClassLifecycleIT` (7) new; `ClassCoachMarksAttendanceIT` rewritten
  for the new rules; three ITs moved from stored ATTENDED to COMPLETED.
  479 unit / 422 IT green (1 skip). Frontend tsc, build, 28/28, call surface
  regenerated. **Not seen signed in.**
- **Any class with no coach 2 hours before its start is cancelled** (owner,
  2026-09-24) — not only one whose coach was suspended. Same job and same
  outcome as phase_bl (`ClassNoCoachCancellationService`: places cancelled, no
  money moved, admin refunds from "Classes cancelled for no coach", waitlist
  closed, everyone told, never takes a coach again); a never-staffed class is
  also flagged `needs_new_coach` on cancel so every existing guard applies.
  Inside the 2-hour window a coachless class takes no registrations, a gym
  can't unassign a coach, and a gym can't create a coachless class. The gym
  timetable warns under an unassigned class. `ClassWithoutCoachCancelledIT` (4);
  `ClassCancelledForNoCoachIT.unstaffedClassUntouched` became
  `unstaffedClassCancelledToo`. 479 unit / 426 IT green. No migration.
  The gym's "complete a coachless class" path now only matters for classes
  that ended before this rule.
- Class-level lists (the coach's My Classes tabs, the gym timetable) still sort
  classes by their date; the lifecycle is per place, shown on each roster row.

## 0.00000 2026-09-23 — booking lifecycle + Admin → Bookings, NOT committed

The owner asked for a complete booking lifecycle. **Session bookings only**
(the `bookings` table: pay-per-session, package-funded, membership-funded,
in-person and online). Class registrations keep their own REGISTERED/ATTENDED
model; extending this to classes is open.

**State machine.** `UPCOMING → ACTIVE` (start time reached) `→ ATTENDED` (the
booking's QR scanned; a scan before the start skips ACTIVE) `→ COMPLETED`
(coach's Mark as completed, only from ATTENDED). Admin: `UPCOMING/ACTIVE/
ATTENDED → CANCELLED`, `UPCOMING/ACTIVE → NO_SHOW`. **The end time completes
nothing** — `BookingAutoCompletionScheduler` (and its test) is deleted.
- Stored: `bookings.status` stays CONFIRMED/COMPLETED/CANCELLED + new
  `NO_SHOW`. UPCOMING/ACTIVE/ATTENDED are CONFIRMED rows told apart by
  `BookingLifecycleStatus.of(booking, now)` from `scheduled_start` and the new
  `attended_at` — no job. Every `BookingResponse` carries `lifecycleStatus`;
  screens split on it, not on the device clock.
- `attended_at` is set in `QrSettlementService.settleSession`, which now locks
  the booking row (`BookingRepository.findByIdForUpdate`) and refuses a
  CANCELLED/NO_SHOW booking. `subjectCancelled` treats NO_SHOW like CANCELLED.
- Client, coach and gym lists (`/api/bookings/client|coach/{id}`) return
  CONFIRMED + COMPLETED only (`findVisibleBy…`). Client/coach/gym UIs have
  **two** tabs for sessions: Upcoming (UPCOMING/ACTIVE/ATTENDED) and Completed.
  The coach's device-local "marked done" set is gone.

**Owner decisions (2026-09-23, asked this session):**
1. Admin cancel **moves no money** — no refund, fee or strike. Seat freed,
   client + coach notified.
2. No-show = **one client strike** (`client_profiles.no_show_strikes`),
   **no money moves**; an unscanned package booking forfeits the session it
   reserved (`package_session_forfeited`).
3. For both: the admin **refunds by hand**, once — Admin → Bookings → Refund
   (`AdminBookingService.refund`: `refundPortionOfSessionPayment` 100% into My
   Credit, package session back, promo use back). Held money on such a
   booking is out of Send money (`QrPayoutService.bookingClosedByAdmin`).
4. Client self-cancel and coach-cancel are **kept** unchanged (they now stamp
   `cancelled_by` CLIENT/COACH; cash reject + suspension cascade stamp SYSTEM).

**2026-09-24 follow-up (owner): admin can toggle any booking between any of
the five states** (Upcoming/Active — whichever the clock says — Attended,
Completed, Cancelled, No-show), from a status row on every card; filter chips
wrap and show counts (`AdminBookingPage.counts`). Leaving CANCELLED takes the
seat back if free; leaving NO_SHOW removes the strike and returns a forfeited
package session. Money is never reversed by a toggle — a client's/coach's own
cancellation refund stays, an admin refund stays (a second refund is refused).
Later the same day: **all six buttons are always clickable** (Upcoming and
Active both mean "live, not checked in"; the server shows whichever the start
time says — `allowedTransitions` now returns everything), and each card shows a
one-line reason for its status (`statusReason` in `pages/admin/Bookings.tsx`).
**Bug found by the new toggle test:** `bookings_completed_by_check` allowed only
COACH/CLIENT/SYSTEM, so any admin completion 500'd — `phase_bo` now widens it
(re-applied to `deeebb` and `fitlink_it`). `BookingLifecycleIT` is 15 tests;
479 unit / 415 IT green.

**Admin → Bookings** (`/admin/bookings`, `AdminBookingController` under
`/api/admin/bookings`): list with status/date/search filters and paging;
detail with payment, QR scan, strikes, history; actions come from the server's
`allowedTransitions` (now: any other state). Corrections change the record
only — no package session, points, payout evidence or completion charges.
History:
`booking_status_changes` table + `AuditLog` events `booking.adminStatus` /
`booking.adminRefund`. Admin double-taps are no-ops (row lock + same-status).

**A real money bug fixed on the way:** a cancelled *cash* booking kept
`payment_confirmation_status = PENDING` and the auto-confirm sweep confirmed
it an hour after the session would have ended — recording a payment and
crediting the coach for cash that never came. `findAllPendingPayment` and the
coach/gym pending-cash lists now take live bookings only, and confirm/reject
refuse a cancelled or no-show booking.

**Also:** the coach's completion runs `chargeCoachForMissingOnlinePlan` only if
an admin never reopened the booking (it isn't idempotent). Admin's
`/complete` bypass now stamps `completed_by = ADMIN`.

**Migration `phase_bo_booking_lifecycle.sql`** — applied to `deeebb` and
`fitlink_it`. Backfills `attended_at` from used QR codes.

**Tests:** `BookingLifecycleStatusTest` (7), `BookingLifecycleIT` (14).
479 unit / 414 IT green, 1 skip. Frontend tsc, vite build, `npm test` 28/28;
call surface regenerated.

**Not verified signed in** — Claude can't type passwords. On 8081 (new code)
+ 5175: admin Bookings list/filters/actions/refund; coach Upcoming shows
Active/Attended badges and Mark as completed only after a scan; client and gym
lists lose cancelled bookings. The owner's 8080 still runs the old code until
restarted.

## 0.0000 2026-09-23 — owner decision: FL-09 (deployment) is the LAST blocker

**FL-09 — "nothing is deployed and there is no safe way to deploy"
(PRODUCTION_READINESS_REPORT.md B9) — moves to the very end of the launch
order.** It is now the last thing done before launch, after every other blocker
(FL-01 … FL-08) **and** after the pre-launch HIGHs (FL-10 … FL-15). Nothing else
in the order changed.

**Why, in the owner's words:** paid hosting starts the day it is switched on,
and the owner will not pay for a server before there is anything to launch. The
Railway free trial has expired, so standing up staging now would start the
monthly bill months early for a server with no clients on it.

**What this means while building:**
- **Keep developing locally.** Backend on 8080, Postgres on 5434, Vite — the
  "Run it" table in §0.00 is unchanged and is still the only environment.
- **Demos run off the laptop through the Cloudflare Tunnel** the owner already
  runs by hand for the iOS app (§0.000, `fitlink--frontend/docs/IOS.md`). That
  covers showing the app to a gym, a coach or an investor on their own phone.
  It is not staging and is not always-on.
- **Do not open accounts or start plans** on Railway, Supabase or any other
  host until FL-09 is actually started.
- **Intended target when FL-09 does start** (decided 2026-09-23, unchanged from
  the report's assumption apart from the database): **Railway** for the backend,
  **Supabase** for Postgres and object storage, **Cloudflare Pages** for the
  referral/link page. Sentry is already wired (§6l).
- **Nothing in FL-09 is cancelled, only deferred** — container/platform config,
  a scripted migration step, a health endpoint, alerts, the `role-guard=report`
  staging run (§0.3) and one rehearsed restore are all still required before
  launch, and they are still the riskiest items because none of it has ever run.
  Expect that work to need real time; it is not a switch to flip on launch day.

**Knock-on for anything deployment-shaped:** work that only matters once
deployed (the `capacitor://localhost` production CORS origin in §0.000, TLS
termination, `TZ` in the environment per §6z A) waits for FL-09 too — write it
down here rather than half-configuring a host.

## 0.000 2026-09-22 — iOS app (Capacitor), NOT committed

The owner asked for FitLink on iPhone: Capacitor 8, **iOS only**, bundle ID
`com.fitlink.app`, backend reached through a Cloudflare Tunnel the owner runs
by hand. **Runbook: `fitlink--frontend/docs/IOS.md`.** Uncommitted in both
repos when written; `git status` is the authority.
- Frontend: `ios/` (SPM, no CocoaPods), `capacitor.config.ts`,
  `src/lib/platform.ts` (`isNativeApp`, `publicWebOrigin`),
  `src/lib/statusBar.ts`, `npm run build:ios` / `ios:build` / `ios:open`,
  `.env.example`. `build:ios` refuses a non-https `VITE_API_BASE_URL`
  (from `.env.ios.local`). Google sign-in is hidden in the app, referral links
  need `VITE_PUBLIC_WEB_URL` there, and the HealthKit plugin is deliberately
  not added.
- Backend: `capacitor://localhost` added to the **dev** CORS origins
  (`SecurityConfig`, `CorsOriginsTest`). Production would need it in
  `allowed-origins`, which `ProductionSafetyCheck` refuses as non-https. Open.
- Verified: unsigned simulator build succeeds; the app launches in the iOS 26.5
  simulator and renders Welcome. **Not** verified on an iPhone or against a
  real tunnel.
- Open: Strava OAuth can't return into the app (needs a deep link); PDF
  downloads in WKWebView are untested.

## 0.00 Start here — state at 2026-09-17

**Everything is committed and pushed** (2026-09-17), in both repos: the UI/UX
audit (§0.0), the in-app QR scanner, admin Send money, and after them the
coach/gym "Waiting to be paid out" view, earnings that count only money that
reached credit, and membership refunds netted out of revenue (Open item 1).
`backend` was pushed before `frontend` (§0.1). Working trees were clean after
the push; `git status` is the authority from here on. **8080 was restarted at
10:21 on 2026-09-17, after the last backend commit**, so it runs everything
above.

**Later on 2026-09-17: Health & Steps — frontend only, committed and pushed.** The
client's daily steps from Apple Health (HealthKit) / Health Connect, in My
Progress. No backend code change (one comment on `FitnessProviderType`): steps and the connection state stay on the phone
(owner may revisit if coaches should see steps). This reverses the
"Strava only, no wearables" note on `FitnessProviderType` — at the owner's
request. Read `fitlink--frontend/native/health/README.md` first; it has the
architecture, what was verified, and every remaining native/store step.
- `src/lib/health/` — one `HealthService` interface; `getHealthService()` picks
  Apple Health / Health Connect / web (always `unavailable`, never data).
  Local-calendar-day keys, strict rejection of NaN/negative/missing days.
- `hooks/useHealthSteps.ts` + `components/HealthSteps.tsx` (section mounts its
  reader only when opened); en + ar strings under `client.healthSteps`.
- `native/health/` — Swift HealthKit plugin (`HKStatisticsCollectionQuery`
  cumulative sum), Kotlin Health Connect plugin (`aggregateGroupByPeriod`),
  entitlements, Info.plist text, manifest, rationale activity. **No Capacitor
  yet, so none of it has run.** `HealthStepStore.swift` type-checks against the
  macOS SDK; the Capacitor bridge and Kotlin are uncompiled.
- `npm test` (new, Node's built-in runner, no dependency): 23 pass in 4 zones.
- Seen signed in as a client on `192.168.8.91:5174`: the real web state, and
  every Android/iOS state driven by a stand-in plugin injected into the tab
  (connect, connected, nothing recorded, read failure, bad data, denied,
  revoked, not installed / update / unsupported, disconnect with and without
  revoke), en + ar + dark, 320/375px. Not a device test.

**2026-09-17, after that: Back navigation everywhere — frontend only.** An
app-wide audit (89 screens, 4 redirects) and its fixes. Most screens already had
`TopHeader`'s Back; what was missing was everything around it.
- **`src/lib/navigation.ts`** — `parentOf(path)`: where Back goes when this tab
  has no FitLink screen behind it (deep link, notification, fresh tab). Read off
  the app's own links, per screen, not "home" for everything. `hasInAppHistory()`
  reads React Router's `history.state.idx`. **Before this, Back on a directly
  opened page left the app** (a fresh tab landed on Chrome's New Tab page).
- **`components/BackButton.tsx`** (`useBack`) — history first, else `parentOf`,
  replacing the entry so the phone's Back does not come back to it. `TopHeader`
  uses it and takes `backFallback`.
- Back turned **on** for 7 screens other pages link to: client Passes, coach
  Earnings + Classes, gym Revenue, Attendance, Tour, Pending assignments.
- **Gym Packages / Sessions / Coaches and admin 360° Tours**: the open coach or
  gym now lives in the history entry's `state`, not component state, so the
  header Back, the phone's Back and a refresh agree. Their separate "All
  coaches" / "All gyms" links are gone. Gym Coaches reads its tab from the URL.
- **`hooks/useUnsavedChangesGuard.tsx`** (+ `useDraftDirty`) — "Leave without
  saving?" via `useBlocker`, portalled to `<body>` so it sits above an editor
  dialog. Compares against last-saved values, so a search box or a self-saving
  toggle does not prompt. On: client Edit profile, coach plan editor, diet +
  grocery editors, Templates, coach + gym Profile, the 3 sign-up forms.
  `allowLeave()` is the after-save override.
- Login got a Back to Welcome. The scanner's "Done" now goes back instead of
  pushing Home (Back from that Home reopened the camera).
- **Two unrelated bugs found while testing, both fixed here.** (1) Gym Profile
  sent an empty bio / Maps URL as `null`, which `updateGym` reads as "leave
  unchanged" — clearing either said "saved" and kept the old value. (2) Coach
  Profile stripped the `data:` prefix off a certification upload, so every
  upload from that screen was refused ("must be an inline data URL") since
  StoredDocumentPolicy landed on 2026-09-01. Sign-up was always correct.
- `npm test` is now 28 (5 new: every route's fallback, checked against the
  router file itself, so a new screen without a parent is caught).
- **Tested signed in, all four roles** (client LAN, coach + gym `127.0.0.1`,
  admin `localhost`): history Back chains, direct entry, browser Back/Forward,
  refresh inside a sub-view, tab-bar leaves, en + ar + dark, sign-out with
  unsaved edits (signs out, no prompt, nothing saved), and save-then-leave on
  gym Profile, client city + goals, coach Specialties, Templates, diet and
  grocery templates. **Not tested:** the coach plan editor (needs a CONFIRMED
  booking — `delivery-verify-coach` has 20/21; Ahmed Tamer has none) and the
  sign-up success path (creating an account needs a typed password).
  Test data created for this (nutrition cert + templates on Ahmed Tamer,
  coach_profile 1) was deleted afterwards; his counts are back to 1 cert,
  1 workout template, 0 specialties, null bio.

### Run it

| What | How |
|---|---|
| Postgres | Postgres.app, port **5434**, data `~/Desktop/Fitlink`. After a laptop restart start it by hand. Trusts local connections (no password). |
| Backend 8080 | `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o spring-boot:run` (launch config `backend`). **JDK 21** — `TypeTag :: UNKNOWN` means the wrong JDK. |
| Frontend 5173 | `npx vite` in `fitlink--frontend` (proxies `/api` to 8080). Launch configs: `frontend` = 5174, `frontend-verify` = 5175 → 8081, `backend-verify` = 8081. |
| Tests | `./mvnw test` (**461 unit**) · `./mvnw -Pit verify` (**131 integration**, needs the `fitlink_it` DB) · frontend `npx tsc --noEmit && npx vite build` · after any API change `npm run call-surface` (the backend test `FrontendCallSurfaceTest` reads it) |
| Graph | `graphify query "<q>" --graph graphify-out/merged-graph.json`; rebuild after changes (commands in `~/CLAUDE.md`). |

**Migrations:** none were added after `phase_at`. A database other than the
local `deeebb` / `fitlink_it` needs `phase_ar`, `phase_as` and `phase_at`
(`src/main/resources/db/`).

### What was built last (read these before touching QR or money)

- **A class waiting for a new coach is listed; still coachless at start − 2h
  it is cancelled** (owner decision 2026-09-20). Client feed and gym
  timetable show it marked "coach being replaced" (waitlist only).
  `ClassNoCoachCancellationScheduler` (5 min, SchedulerLock) cancels it at
  start − 2h — or on the next run if flagged later, even once started; not
  once ended; not if reassigned — closes the waitlist, tells clients, waitlist
  and gym, and **moves no money**: held payments are unsendable and wait in
  Admin → **Classes cancelled for no coach** for a per-place or bulk refund
  (`ClassNoCoachRefundService`). A cancelled class can never take a coach.
  **`phase_bl`** — applied to `deeebb` and `fitlink_it`.
  `ClassCancelledForNoCoachIT`; SECURITY-QR.md "A class without its coach
  pays nobody".
- **Suspended coach or gym: the scanner and nothing else** (owner decision
  2026-09-19). A suspended COACH / GYM_MANAGER signs in (client and admin still
  do not); the principal is marked suspended and `SecurityConfig`'s last rule
  (`SuspendedAccountAccess`) allows only `GET /api/auth/me`,
  `GET /api/auth/account-status` (new), `POST /api/auth/logout`,
  `POST /api/auth/logout-all`, `GET /api/auth/sessions`, `POST /api/qr/verify`
  — 403 for the rest. The scanner (`SuspendedScannerPolicy`) redeems only the
  coach's live package passes / the gym's live membership entry passes;
  anything else is `SUSPENDED_PASSES_ONLY`, and with no such client it is off
  (`SCANNER_DISABLED`). Money stays HELD (PAYEE_SUSPENDED), points go to the
  client. Front: its own tiny router (`router/suspendedStaff.tsx`,
  `pages/auth/SuspendedStaffHome.tsx`). **`phase_bh`** (qr_scan_events accepts
  SCANNER_SUSPENDED) — applied to `deeebb` and `fitlink_it`.
  `SuspendedStaffScannerOnlyIT`; SECURITY-QR.md "Suspended coach or gym".
  **Widened 2026-09-20 (owner): a paid package gets finished.** A suspended
  gym's scanner also redeems its affiliated coaches' package passes (coach's
  share sendable, the gym's waits); suspending a coach keeps booked package
  sessions (one-off paid ones still cancelled + refunded) and their session
  codes redeem on the suspended scanner; a suspended gym assigns package
  sessions awaiting a coach (pending list / reassign / confirm / coach list
  allowlisted for GYM_MANAGER, package sessions only, 409 otherwise) — UI in
  `SuspendedGymPackageSessions.tsx` on the suspended screen.
  `SuspendedPackageWorkCarriesOnIT`.
- **In-app QR redemption** (2026-09-16). The QR is text
  `FITLINK:REDEEM:v1:<token>` (`QrPayload`), never a link — the old
  `/qr/<token>` browser page is gone. Only **Scan Client QR**
  (`/coach/scan`, `/gym/scan`, `pages/qr/ScanClientQr.tsx`; camera behind
  `lib/qrReader.ts`) redeems, via `POST /api/qr/verify`, which 403s every
  role but COACH / GYM_MANAGER in the controller itself. 10 invalid scans in
  10 min lock a scanner out. `SECURITY-QR.md` → "Where a code can be redeemed".
- **Admin Send money** (2026-09-16, owner decision). **A scan no longer pays
  anyone.** Card/credit money stays HELD in admin credit; the booked coach/gym
  scanning the code makes it sendable; Admin → QR → **Send money** pays the
  stored split once (`QrPayoutService`, `/api/admin/payouts`), refused on the
  server unless a code for it was scanned by a current party. Points still
  come on the scan. Cash is unchanged. A membership dispute refund while HELD
  now comes out of admin credit. `SECURITY-QR.md` → "Money: the scan makes it
  sendable, admin sends it".
- **Verified live 2026-09-16** in the owner's Chrome against 8080: client pass
  decodes to the payload; a non-booked coach is refused; an expired code is
  refused; the booked coach (Ahmed Tamer) redeems package #6 with no money
  moving; Send money shows it READY, sends 1,200 EGP, refuses a second send.

### Open — candidates for the next session

1. ~~**Coach/gym can't see "scanned, waiting for admin to send".**~~ **Built
   2026-09-17, committed and pushed.** `GET /api/coaches/{id}/payouts/waiting` and
   `GET /api/gyms/{id}/payouts/waiting` (`QrPayoutPartyController`, owner-only
   by OwnershipGuard's default — `payouts` is in no allowlist) return each held
   payment's share for that party with the admin queue's own status (READY =
   waiting for admin; NOT_SCANNED; SCANNER_NOT_BOOKED_ENTITY). Gym includes
   held memberships. A collapsible **Waiting to be paid out** section
   (`components/WaitingPayouts.tsx`, en + ar) sits at the top of Coach →
   Earnings and Gym → Revenue. 6 new tests in `QrPayoutIT` — sessions,
   memberships and classes (a class pays the class's gym, not the coach's
   affiliation; an unstaffed class is the gym's alone) — 137 IT, 461 unit
   green; call surface regenerated. **Seen signed in** 2026-09-17 as Delivery
   Verify Coach on `127.0.0.1:5174`, en and ar: payment #23, 3,500 EGP, "Not
   scanned yet". Gym Revenue not seen signed in (both local gyms have nothing
   held; the API returns `[]` for them). Each row still runs one credential
   query (same as the admin queue) — fine at current volume.
   **Earnings leave out held money (owner decision 2026-09-17, pushed).**
   Coach earnings and gym revenue — Earnings, Revenue, both Home screens and
   both PDFs — count a card/credit payment or membership fee only once it is
   no longer HELD, dated `COALESCE(released_at, paid_at)` (membership:
   `purchased_at`), i.e. the day admin sent it. New `findCredited…` queries in
   `PaymentRepository`; the four old package/class `findCompleted…` queries are
   gone. Admin **Top Performers** still ranks by sales, held or not (it keeps
   `findCompletedByCoachIdSince` / `…ByGymIdSince`). 4 more `QrPayoutIT` tests —
   141 IT, 461 unit green. **Seen signed in** after an 8080 restart, as
   Delivery Verify Coach: Total earnings 0 (month and all-time) while
   "Waiting to be paid out" still shows the 3,500.
   **Membership refunds now net out of revenue** (2026-09-17, pushed).
   Session/class/package refunds already came off the payment's split columns;
   a membership has no payment row, so Gym Revenue (and admin Top Performers)
   counted its full `price_paid`. Now `GymRevenueService.netOfRefund` takes off
   refunds from `DisputeRepository.findMembershipRefundsByGymId` (null
   `refund_amount` = the whole fee, as `redeem` treats it). Admin **platform**
   metrics still count gross charges for memberships and payments alike. 142
   IT green. Live on 8080 since the 10:21 restart; no local membership has a
   refund, so there is nothing to see on screen.
2. **The UI audit's 21-part final report** (§0.0, "Next, in order" item 4) — the
   only audit deliverable left. Raw material is in §0.0.
3. **Store build.** The owner wants App Store / Google Play; **no Capacitor
   yet** (owner, 2026-09-16). When wrapped: a native reader behind `QrReader`
   (e.g. `@capacitor-mlkit/barcode-scanning`), `NSCameraUsageDescription`,
   `android.permission.CAMERA` — `SECURITY-QR.md` has the text.
4. **360 tour is blocked on file storage (R2)** — the top item before this work.
5. Smaller: a "send all ready" button; QR rate limits are in-memory per
   instance; §0.2a items 10 (tests are perimeter) and 11 (no pagination);
   owner decision still deferred on client gym areas.

### Local data changed by the 2026-09-16 live check

In `deeebb`: package #6 (Delivery Verify Client × Ahmed Tamer) has one scanned
visit and +15 points; payment #24 is RELEASED — Ahmed Tamer's balance 1,200,
admin credit 5,000 → 3,800. Package #5 / payment #23 (3,500 EGP, Delivery
Verify Coach) is still HELD and unscanned, a ready fixture for a future Send
money check. Test accounts and password: "Test accounts left in `deeebb`".

### Gotchas worth knowing before the next change

- **Claude may not type passwords.** Anything signed-in is done in the owner's
  Chrome (Claude in Chrome), not the Browser pane. One sign-in per origin, so
  client + coach + admin at once need three origins: `localhost:5174`,
  `127.0.0.1:5174`, `<LAN IP>:5174`. The owner's Vite on 5173 listened on IPv6
  only, so `127.0.0.1:5173` was refused.
- A sign-in in one of those tabs can change under you — check `/api/auth/me`
  in the same call as anything identity-sensitive.
- `BarcodeDetector` and the camera exist only on secure origins (https or
  `localhost`); on a LAN IP the scanner falls back to jsQR and has no camera.
- A background tab throttles timers: a pass countdown there lags and the code
  expires unrefreshed. Also why the scanner does not start the camera in a
  hidden tab.
- `RoleGuard` short-circuits admins — never rely on it alone to keep admins out.
- A `@Modifying(clearAutomatically = true)` claim query detaches entities the
  caller still credits (`Entity not managed`); the membership claim uses
  flush only.
- zxing in tests needs `DecodeHintType.PURE_BARCODE` for generated images, or
  some tokens' codes fail to decode (was a flaky test).

---

## 0.0 The app-wide UI/UX audit (started 2026-09-12) — committed 2026-09-17

**Committed and pushed 2026-09-17** (§0.00). The file lists and "Uncommitted"
notes below are historical. Only the final report is still open.

> **Hand-off, 2026-09-14 — where it stands.**
> - **Done**, in the order of the sections below: brand system, page titles,
>   code splitting, the signed-out screens, the step-3 code pass, QR codes that
>   live until the session ends, device-bound rotating passes, tests for
>   scan-takes-a-session plus the `qr_credentials` sweeper, **the signed-in
>   client pass, with every finding fixed** but one the owner deferred, and
>   (later on 2026-09-14) **the signed-in coach pass, every finding fixed,
>   plus three owner decisions implemented** — see "The signed-in coach pass"
>   and "Owner decisions closed" — and **the signed-in gym pass, every finding
>   fixed** (frontend only) — see "The signed-in gym pass" — and **the signed-in
>   admin pass, every finding fixed** (frontend only) — "The signed-in admin
>   pass". All four roles are done.
> - **Later on 2026-09-14: checklist 11–13 for admin, and its findings
>   fixed.**
>   - **Click-through:** 64 view-only presses, then owner-approved writes
>     (invalid submits, throwaway rows, off-and-on toggles). See "Checklist
>     11–13, admin …".
>   - **Fixes:** plain-English validation messages, promo expiry as the last
>     valid day (`phase_at`, applied), a 100% cap, and a shared `Dialog` on
>     every modal. See "Admin findings fixed".
> - **Done since:**
>   - 8080 restarted and the new wording seen live.
>   - Checklist 11–13 for **client** (23 screens view-only, then approved
>     writes), and a `Dialog` focus fix it found.
>   - On 2026-09-15, checklist 11–13 for **coach** (14 screens view-only, then
>     approved writes), with the fetch guard installed before mount.
>   - See "Checklist 11–13, client …" and "… coach …".
> - **2026-09-15: the four coach findings are fixed** (owner: "fix all four")
>   — see "Coach findings fixed". **8080 must be restarted** before the
>   template Delete button or the new messages work in the app.
> - **2026-09-16: checklist 11–13 for gym is done** — every role is now
>   clicked through — and **its five findings are fixed** (owner: "fix all
>   five"; a membership tier costs more than 1 EGP). See "Checklist 11–13,
>   gym" and "Gym findings fixed". 8080 was restarted at 15:52 and the backend
>   half was seen live. The probe now lives in
>   `fitlink--frontend/tools/ui-click-probe.js`.
> - **Later on 2026-09-16: the English-copy findings are fixed** — the three
>   named, plus a fourth of the same shape in My Bookings. See "English-copy
>   findings fixed".
> - **2026-09-16, later: in-app QR redemption.** The owner asked for the
>   "secure in-app QR redemption" brief on top of the existing QR system. Most
>   of it already existed (opaque signed tokens, hashes only, single use,
>   30 s passes, session-derived scanner, relationship check, rate limits,
>   audit). What was actually added:
>   - **The QR is no longer a link.** It encodes `FITLINK:REDEEM:v1:<token>`
>     (`QrPayload`); the old `<frontend>/qr/<token>` let the phone's own
>     camera open a browser page that redeemed it. `/qr` routes and
>     `VerifyScan.tsx` are deleted. The server unwraps the payload itself and
>     refuses a bare token.
>   - **In-app scanner** `/coach/scan` and `/gym/scan` (`pages/qr/ScanClientQr.tsx`),
>     linked from both Homes. Camera + decoding behind `lib/qrReader.ts`
>     (getUserMedia; BarcodeDetector, else `jsqr` — new dependency, loaded
>     with the screen only). Result states and client instruction lines in en
>     and ar (`scanner.*`, `client.passes.instruction/inAppOnly`).
>   - **Invalid-scan lockout** in `QrRateLimiter`: 10 INVALID/REVOKED/
>     NOT_AUTHORIZED per scanner per 10 min (30 per address).
>   - **Scanner role enforced in the controller** (403 unless COACH or
>     GYM_MANAGER) — `RoleGuard` lets admins through, so an admin used to reach
>     the endpoint (refused later as NOT_AUTHORIZED, but still).
>   - `VerifyResponse.redeemedAt` (server clock) for the success screen.
>   - Tests: `QrInAppRedemptionIT` (16, the brief's seven attacks over HTTP),
>     `QrPayloadTest` (15), `QrVerificationServiceTest` (8). Totals now
>     **459 unit + 121 integration**, 0 failures. Call surface regenerated (406).
>   - **Owner decision: FitLink is going to the App Store / Google Play, but
>     no Capacitor yet.** When it is wrapped, add a native reader behind
>     `QrReader` and the iOS/Android camera permission strings — details in
>     `SECURITY-QR.md`, "Where a code can be redeemed".
>   - **Seen in the owner's Chrome (5173, coach):** Home card → scanner
>     screen, English and Arabic RTL, no console errors; camera permission
>     granted and the FaceTime camera opens live at 1280×720 and stops cleanly
>     (no torch on a MacBook, so no flash button — correct); a real
>     `QrImageService` PNG decodes to the exact payload with both
>     BarcodeDetector and jsQR. The live preview itself was not watched: the
>     Claude tab-group window stayed `document.hidden`. That turned up two
>     fixes, both in: a scanner opened in an already-hidden tab no longer starts
>     the camera, and `video.play()` is no longer awaited (Chrome holds it
>     pending in background tabs, which stalled the decoder).
>   - **Admin Send money (owner decision 2026-09-16).** A scan no longer
>     releases held card/credit money. It stays in admin credit; Admin → QR →
>     **Send money** tab lists held payouts (READY / NOT_SCANNED /
>     SCANNER_NOT_BOOKED_ENTITY) and sends the stored split, refused on the
>     server unless the code was scanned in the app by the booked coach/gym
>     (`QrPayoutService`, `QrPayoutAdminController`, `/api/admin/payouts`).
>     Points still come on the scan (owner); "Used" label kept (owner). Fixed
>     on the way: a membership dispute refund while HELD debited the gym, now
>     admin credit. `QrPayoutIT` (10). Totals **461 unit + 131 integration**.
>     Checked: USED is written only by a successful in-app verify.
>   - **8080 needs a restart** for any of this; until then 8080 still draws
>     URL codes and the new scanner's scans come back INVALID. Not yet scanned
>     phone-to-camera end to end.
> - **Open:** the final report, the 21-part one from the owner's prompt. The
>   per-role and checklist sections above are its raw material.
>
>   Commits remain the owner's call (not now, owner, 2026-09-14). Restart
>   8081 only if it is used.
> - **Owner decisions:** all closed except client gym areas, deferred
>   2026-09-14. Closed the same day: a scanned package booking that is
>   cancelled **hands its session back** · `qr_credentials` retention is
>   **7 days** · `/coach/browse-clients` is **relinked** from My Clients ·
>   validation messages are **plain English, in the backend** · a promo
>   code's expiry date is its **last valid day** · percentage discounts are
>   **capped at 100%**.
> - **Tests at hand-off:** 461 unit + 131 integration, 0 failures (2026-09-16, after Send money).
>   Frontend `tsc` and `vite build` clean; call surface 407. **Maven
>   needs JDK 21**: the default `java` here is 24, and `TypeTag :: UNKNOWN`
>   means that, not broken code (§1).

### What was asked, and what actually applies

The owner supplied a long "lead engineer" prompt: audit and polish the *whole*
app — every role, every screen — in a GOAL → CONTEXT → ACTION → VERIFY → STOP/
CONTINUE loop; a premium, modern fitness look in the logo's turquoise + white;
mobile-first; a 19-point web-quality checklist; a 21-part final report. It was
checked against the code before anything was applied, and several of its
parameters were wrong. **The corrected brief — this is what to apply:**

| The prompt said | What applies (owner decisions 2026-09-12 in bold) |
|---|---|
| Brand colour `#18CCD8` | **Keep `#00C4CC`** (teal-500): logo tile and `theme-color` |
| White text on turquoise | **Fills that carry text are `#007378` with white labels** (5.64:1), both themes. Brand text, links, active icons, focus ring: `#007378` light / `#26D5E4` dark. Use `bg-brand-fill` / `text-brand` tokens, never hex |
| No dark UI | **Dark mode stays.** Every colour change must be made in both themes (`src/index.css`) |
| Test 320–1440px, desktop navigation | **It is a mobile app — keep the 430px phone shell.** Every layout (admin too) is `.app-shell`; wide windows show a centred column. No desktop layouts |
| *(silent)* | English + Arabic, RTL. Every copy change needs an `ar` key; layouts must mirror. Admin screens are English-only |
| Logo's black part is now white | **Done** — see below |
| Messaging, email verification, onboarding | **Do not exist — do not build them.** Nearest: coach inquiries; role choice is on Welcome |
| "Job postings" | Exist as gym positions / coach hiring (`/coach/jobs`, `/gym/positions` redirect) |
| BookSlot → ConfirmBooking → Pay → `createBooking` | Card path only. `ConfirmBooking` calls `createBooking` itself for four other methods; `ClassPay` and `PackagePay` are separate purchase paths — six creation paths to protect |
| 403 role / 404 ownership / 409 / 500 | Also **400** (validation, §6x), 405, 429, 503. 404 *with* a body is `ResourceNotFoundException`; empty is OwnershipGuard |
| Footer links, copyright year | No footer exists: **N/A, not FAIL**. Do not add one to pass a checklist |
| Black is not a brand colour | True for brand. `bg-black/40–70` photo scrims and modal backdrops are structural and stay |

Existing design rules live in the frontend repo — `design-system/fitlink/MASTER.md`
and `UX_RULES.md`. Extend them; do not start a parallel system.

### Done and verified — frontend

1. **Brand system.** Logo is white F + white L on the cyan tile; source kept at
   `design-system/fitlink/logo-source.jpg` (outside `public/`, so not shipped).
   `scripts/trim-logo.py` was rewritten to key white letters off the tile and
   emits `logo-mark.png` (5.6KB), `logo-tile.png` (8.2KB, was 71KB),
   `logo-favicon.png` (one favicon, replacing the dark/light pair) and
   `apple-touch-icon.png` (full-bleed). Tokens: `--color-brand-fill: #007378`
   in both themes, `--color-brand: #007378` in light, focus ring
   `var(--color-brand)`. Remaining hard-coded teal hex (Icons `ACTIVE`, Logo
   `brand` tone, Forgot/Reset password SVGs, LineChart default) now use the
   token — `var()` does resolve in SVG presentation attributes, checked. The
   indigo "Online" chips (RescheduleWidget, coach Availability, client
   CoachDetail) use `text-brand bg-surface-tint-1`. `MASTER.md` palette table
   updated. Checked in the browser at 375px, light and dark.
   `bg-brand-fill` also colours ~70 selected chips/tabs, which darkened with
   the token — intended.
2. **Page titles**: `TopHeader` sets `document.title` to `"<title> · FitLink"`
   and restores `FitLink` on unmount (translated; every header screen).
   **Meta description** added to `index.html`.
3. **Route-level code splitting**: `src/router/index.tsx` uses route `lazy` for
   every screen except Welcome, Login, AccountSuspended and the four layouts.
   Entry JS **1.83MB → 566KB**; the 360° viewer (668KB) loads only on tour pages.
4. `loading="lazy" decoding="async"` on portfolio photos (3 screens), the admin
   gym cover and penalty-appeal evidence.
5. Every signed-out screen (welcome, login, forgot/reset, the three sign-ups,
   `/qr`, 404) at 320px in English and Arabic RTL: no horizontal overflow; the
   custom 404 renders.

### Done and verified — backend: §6ab

Signed-out 401s on the sign-up and welcome screens (specialties, hero slides),
a new narrow public gym directory for coach sign-up, and the hero-slide write
made admin-only. **387 unit + 67 integration, 0 failures**; both fixes
mutation-checked.

### A regression introduced and fixed in this work — know it

`tools/extract-call-surface.mjs` found screens only through static imports and
`element: <X`. The lazy router hid almost all of them: the regenerated snapshot
shrank to 4 screens / 40 rows (the backend test's floors would have caught it,
CI too). The extractor now also reads `lazy: () => import('…')`. The regenerated
snapshot is equivalent to the old one — 405 rows, 78 screens, 8 conditional —
except RegisterCoach's `gyms/search` → `gyms/directory`, and five rows now
naming `RouteFallback.tsx` instead of `client/Home.tsx` as their example screen
(same triples). **If `npm run call-surface` ever prints a tiny screen count,
that is what broke.**

### Uncommitted — historical: all of it was committed on 2026-09-17

**At hand-off, 2026-09-14, after the admin pass.** `git status` is the
authority; this is what it showed. Both branches were level with `origin` (0
ahead, 0 behind), so nothing below has been pushed. The "Uncommitted" note at the end of each section below
says which change a file belongs to — several files (`QrCredentialService`
most of all) carry more than one, so splitting commits by change means
splitting hunks.

| Repo | Modified | New — must be `git add`ed |
|---|---|---|
| backend — 31 modified, 13 new | `HANDOFF.md`, `SECURITY_ENDPOINT_AUDIT.md`, `baseline_2026_08_30.sql`, `frontend-call-surface.json`; auth `RolePolicy`, `SecurityConfig`; booking `BookingRepository`, `BookingServiceImpl`; gym `GymController`, `GymDtos`, `GymService`, `GymServiceImpl`; nutrition `GroceryDtos`, `NutritionDtos`, `ClientDietPlanServiceImpl`, `ClientGroceryListServiceImpl`, `DietPackageEligibility`; `PenaltyServiceImpl`; pkg `ClientPackage`, `ClientPackageService`, `ClientPackageServiceImpl`, `PackageCancellationServiceImpl`; qr `QrHolderController`, `QrCredential`, `QrCredentialRepository`, `QrCredentialService`, `QrSettlementService`; `RescheduleServiceImpl`, `SuspensionCascadeService`; tests `RoleGuardTest`, `it/support/Fixtures` | `qr/service/QrCredentialSweeper`; `phase_ar_qr_codes_live_until_session_end.sql` and `phase_as_qr_passes_bound_to_device.sql` (both already applied locally, §0.1); tests `it/PackageSessionReservationIT`, `it/PublicCatalogueIT`, `it/QrCredentialPurgeIT`, `nutrition/service/DietPackageEligibilityCodeTest`, `penalty/service/MissingPlanSessionReturnTest`, `qr/service/QrCredentialLifetimeTest`, `QrDevicePassTest`, `QrPackageSettlementTest`, `QrPassDrawRaceTest`. `MAINTENANCE.md` is untracked too and predates all of this |
| frontend — 81 modified, 2 staged deletions, 5 new | `design-system/fitlink/MASTER.md`, `index.html`, `scripts/trim-logo.py`, `tools/extract-call-surface.mjs`, `public/img/logo-mark.png`, `logo-tile.png`; `src/index.css`, `src/router/index.tsx`, `src/types/index.ts`, `src/lib/format.ts`, both locale files; api `client`, `gyms`, `qr`; components `Badge`, `CardRating`, `Fields`, `Icons`, `LanguageToggle`, `LineChart`, `Logo`, `PasswordField`, `QrPassCard`, `RescheduleWidget`, `StarRating`, `TopHeader`, `TrainingHistoryEditor`, `VenueCard`; pages `RouteFallback`; admin `Dashboard`, `Documents`, `Gyms`, `LoyaltyPerks`, `PenaltyAppeals`, `PromoCodes`, `QrCodes`, `SessionCountOptions`, `Specialties`, `Users`; auth `ForgotPassword`, `RegisterCoach`, `ResetPassword`; client `CoachDetail`, `Diet`, `EditProfile`, `Explore`, `Grocery`, `GymDetail`, `Home`, `Inquiries`, `MyBookings`, `MyMemberships`, `MyPackages`, `MyPasses`, `Perks`, `Profile`, `Referrals`; coach `Availability`, `BrowseClients`, `ClientDetail`, `Clients`, `DietPlans`, `Earnings`, `GroceryLists`, `Home`, `Invitations`, `JobBoard`, `Profile`, `Templates`; gym `Attendance`, `BrowseCoaches`, `Classes`, `CoachDetail`, `Home`, `Memberships`, `MyCoaches`, `Packages`, `Positions`, `Revenue`, `Sessions` | `src/lib/passes.ts` — **`MyPasses` imports it; commit without it and the build breaks** — `tools/ui-audit-harness.js`, `public/img/logo-favicon.png`, `public/img/apple-touch-icon.png`, `design-system/fitlink/logo-source.jpg`. **Staged deletions** (`git rm`): `public/img/logo-favicon-dark.png`, `logo-favicon-light.png` |

### Step 3, the code pass — what needs no signed-in session (2026-09-12)

Claude may neither type passwords **nor create accounts**, so the signed-in
half of step 3 waits on the owner. Everything checkable from source was done
first:

- **The client's QR screen had no door.** `/client/passes` (`MyPasses`) was
  added in `93430b0` (2026-08-25) and nothing ever linked to it — and no other
  client screen shows a QR. That is the scan that releases held money, confirms
  cash, opens the gym door and awards every loyalty point. **Owner decision:
  a Profile row plus a Home card.** The card shows only while My passes has
  something on it, by that screen's own rule (a live non-membership code, or an
  unexpired membership). Its 7 `client.passes.*` keys were missing from *both*
  locales — English fallbacks hid it, Arabic showed English. Added.
- **Hard-coded English, now keyed in en + ar:** all of `QrPassCard` (the
  countdown is a `<Trans>` so Arabic can reorder it), Explore's rating filter
  "Any" ×2 (`filters.anyRating`), `TrainingHistoryEditor`'s "To"
  (`training.to`), client Home's " · with {name}" (existing
  `client.home.withCoach`) and "+N more sessions →" (`moreSessions`, with the
  Arabic zero/two/few/many forms and a left arrow).
- **Coach Invitations:** the inviting gym's contact email and phone were plain
  text; now `mailto:` / `tel:`.
- **Routes nothing links to, sorted:** `/coach/jobs`, `/coach/invitations`,
  `/gym/positions`, `/gym/sessions` are redirects; `/coach/classes` is embedded
  in My Bookings; `/client/grocery` is a real route by design; `BookSlot` *is*
  reached, from Home's `sessionTo` variable (a static link scan misses it).
  **`/coach/browse-clients` is genuinely dead** — no link since `a6561b2`
  (2026-08-09). Left in place; delete or relink was the owner's call —
  **relinked from My Clients, 2026-09-14** ("Owner decisions closed").
- **Session and class codes died fifteen minutes after purchase**, so a session
  booked days ahead arrived with a dead code nobody could replace. Found here,
  fixed the same day — next section.

Verified: `tsc --noEmit` 0, `vite build` 0, en/ar key sets identical modulo
Arabic plural forms, 0 keys used in code but missing, call surface regenerated
(405 triples — the only change is `qrApi.mine`'s example screen, MyPasses →
Home), the "To" label renders on coach sign-up with a clean console. **Not yet
seen in a browser** when written: the Home card, the Profile row, My passes and
Invitations. **Since seen** (2026-09-14): the first three in the client pass (the
QR pass rendered), Hiring's jobs tab in the coach pass. Hiring's
`?tab=invites` tab was never opened.

### Session and class QR codes live until the session ends (2026-09-12)

**Owner decision:** a session's or class's code works until that session or
class ends — dead the moment it ends, scanned or not — and one scan spends it.

- `QrCredentialService.issueForBooking` / `issueForClass` set `expires_at` to
  `bookings.scheduled_end` / `class_date + end_time`. `regenerate` follows the
  same rule. (Packages and memberships changed again the same day — next
  section.)
- **Single use was already true** (consume → `USED`, guarded by `@Version`).
  What the longer life exposed, now closed:
  1. **Regenerate reopened a spent code.** Admin regenerate of a scanned
     session or class code minted a fresh ACTIVE one — `revokeInternal` skips
     anything not ACTIVE — that scanned, settled and paid points again. Now 409,
     as is regenerating a session or class that has ended. (Package and
     membership passes cannot be regenerated at all now — next section.)
  2. **A cancelled booking kept a working code** — none of the six cancel paths
     revokes it, and fifteen minutes had hidden that. `subjectCancelled` refuses
     it in `verify` (outcome REVOKED; the scanner sees "INVALID QR CODE"), again
     in `consumeAndSettle`, and hides it from the holder's list and image.
  3. **Class-registration rows are reused** on re-registering, so the new code
     hit `uq_qr_active_class` against the old, still-live one. `issueForClass`
     revokes the old one first.
  4. **Reschedule** — the only path that moves a booked session — now calls
     `followReschedule`, moving the code's expiry to the new end.
- Frontend `QrPassCard`: session and class codes show "Valid until {date,
  time} · single use" rather than a seconds countdown, and a single-use note
  rather than "expires in seconds" (en + ar). Entry passes are unchanged.
- **`phase_ar_qr_codes_live_until_session_end.sql` is NOT applied.** Data only,
  no schema change (baseline untouched): gives unscanned ACTIVE codes for
  sessions and classes still ahead the expiry the new rule would have given
  them. Until it runs, existing bookings keep their dead codes. Claude cannot
  enter the database password — the owner runs it against `deeebb`.
- Verified: `./mvnw -Pit verify` **402 unit + 67 integration, 0 failures**. The
  new `QrCredentialLifetimeTest` (15) was mutation-checked: each of the six
  rules — session expiry, class expiry, the cancelled check, regenerate-used,
  revoke-on-reregister, followReschedule — broken in turn, each caught. Frontend
  `tsc` 0, `vite build` 0. Not seen in a browser (needs a signed-in client with
  a booking).
- Uncommitted, backend: `QrCredentialService`, `QrSettlementService`,
  `QrHolderController`, `RescheduleServiceImpl`, **new**
  `QrCredentialLifetimeTest`, **new** `phase_ar_…sql`. Frontend: `QrPassCard`,
  both locale files.

### Package and membership passes rotate on one device; scans take package sessions (2026-09-12)

**Owner decisions:** package and membership codes are available until the
package or membership ends, but a copy is worthless — they exist only in the
signed-in app of the account that drew them. A session-count package loses a
session at every scan, and **a scan is the only thing that takes one**: the
package pass for a walk-in, a booked session's own code for a booking.

A QR image cannot tell a copy from the original, so "invalid if copied" is
three mechanisms, not one:

- **Thirty-second codes** (`fitlink.qr.ttl-seconds.pass`, replacing
  `.settlement` 900 and `.entry` 60), minted on demand, each refresh revoking
  the last.
- **Bound to the auth session that minted them** — new
  `qr_credentials.auth_session_id`. `verify` and `consumeAndSettle` refuse a
  pass whose session is signed out, revoked, expired or null
  (`deviceBindingBroken`), and the image endpoint serves it to that session
  only. Signing out kills a pass at once.
- Not listed by `GET /api/users/{id}/qr`, and admin `regenerate` refuses them —
  a regenerated pass would be bound to no device.

Packages:

- **No code at purchase any more.** New
  `POST /api/users/{userId}/packages/{clientPackageId}/pass` (CLIENT;
  OwnershipGuard pins both ids, the handler checks the holder) mints one after
  `ClientPackageService.requireScannable`: not rejected, coach assigned,
  unexpired, and a session left that no upcoming booking reserves. A pending
  cash package draws CONFIRM_CASH.
- `settlePackage` runs per visit. The first scan settles the purchase (confirms
  the cash or releases the held card money) and earns the purchase points;
  **every scan takes one session** and earns +5. `requireScannable` is
  re-checked inside the consuming transaction.
- **`completeBooking` no longer subtracts.** `settleSession` does, when a
  package-funded booking's code is scanned. `countConfirmedByClientPackageId`
  now excludes bookings whose code is USED, so a scanned-not-yet-completed
  booking is not counted twice. A booking completed unscanned takes nothing.
  `chargeCoachForMissingOnlinePlan` gives a session back only if a scan took
  one. A coach's CONSUME on a late cancellation still subtracts — a decision,
  not a scan.
- `verify` refuses a live pass whose package has ended or has no sessions, or
  whose membership has ended (`subjectSpent`, outcome EXPIRED).

**A bug this fixed that predates it:** `QrPassCard` put the image URL in
`<img src>`, but auth is a bearer header and a browser never sends one with an
`<img>`. The image endpoint answered 401, so **no client has ever seen a QR
render** — hidden because My passes had no link. The card now fetches the image
through `api.blob`, which sends the header.

Frontend: My passes draws a pass for each scannable package (`lib/passes.ts`
mirrors `requireScannable`), captioned "Each scan uses a session · N left" or
"Scanned each visit · until {date}"; Home's card counts scannable packages; the
screenshot note says the pass works only on this device (en + ar).

**`phase_ar` and `phase_as` were applied on 2026-09-14** — both to `deeebb`,
`phase_as` also to `fitlink_it`. No password was involved: the local Postgres on
5434 trusts local connections, which is worth knowing before assuming a
migration needs the owner. `phase_as`'s schema part (column, FK
`ON DELETE SET NULL`, index) is also hand-patched into the baseline.

What they changed in `deeebb`: 2 session codes extended to their session's end
(0 class codes were due); the column, FK and index added; 2 unbound package
codes revoked; 0 session subtractions, because no package booking was
scanned-but-unfinished. `fitlink_it` took the schema only. Neither file is
re-runnable — `phase_as` has no `IF NOT EXISTS` on the FK, so a second run
errors rather than duplicating. For another environment:

```bash
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d deeebb -v ON_ERROR_STOP=1 -f src/main/resources/db/phase_ar_qr_codes_live_until_session_end.sql
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d deeebb -v ON_ERROR_STOP=1 -f src/main/resources/db/phase_as_qr_passes_bound_to_device.sql
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d fitlink_it -v ON_ERROR_STOP=1 -f src/main/resources/db/phase_as_qr_passes_bound_to_device.sql
```

Uncommitted, backend: `QrCredential`, `QrCredentialService`,
`QrSettlementService`, `QrHolderController`, `QrCredentialRepository`,
`RolePolicy`, `BookingRepository`, `BookingServiceImpl`, `ClientPackageService`,
`ClientPackageServiceImpl`, `PenaltyServiceImpl`, the baseline,
`SECURITY_ENDPOINT_AUDIT.md`, `frontend-call-surface.json`, **new**
`QrDevicePassTest`, `QrPackageSettlementTest`, `phase_as_…sql`. Frontend:
`api/client.ts`, `api/qr.ts`, **new** `lib/passes.ts`, `QrPassCard`,
`client/MyPasses`, `client/Home`, both locale files.

Verified: `./mvnw test` **421 unit, 0 failures** (19 new — `QrDevicePassTest`
12, `QrPackageSettlementTest` 7). Mutation-checked, twelve rules broken one at
a time and every one caught: the device check, the run-out check, a refresh
revoking the last pass, binding to the device, regenerate refusing passes,
cash mode, the 30s lifetime, a booked scan taking its session, a walk-in scan
taking one, purchase points once, the reservation re-check, releasing only
HELD money. Frontend `tsc` 0, `vite build` 0; call surface regenerated (406
triples, +`qrApi.packagePass`). After the migrations, `./mvnw -Pit verify`:
**421 unit + 67 integration, 0 failures**. The reservation JPQL, the completion
change and the penalty guard had no test of their own when this was written —
**they do now, and `qr_credentials` is swept: next section.** Nothing has been
seen in a browser.

### Tests for scan-takes-a-session, and a `qr_credentials` sweeper (2026-09-14)

**Tests — 12 new, each mutation-checked**: the rule broken, only the test
class that should catch it run, the file restored from a backup and compared
byte-for-byte.

| Rule | Test | Broken how → caught by |
|---|---|---|
| A booking whose code is USED stops reserving (the `NOT EXISTS` in `countConfirmedByClientPackageId`) | `PackageSessionReservationIT`, real Postgres | clause removed → `scannedBookingNoLongerReserves`, `walkInNotRefusedByADoubleCount` |
| Completion takes no package session | same | `consumeSessionIfApplicable` put back in `completeBooking` → both `Completion` tests |
| `existsUsedByBookingId` counts USED only | same | status filter dropped → `onlyAUsedCodeOnThatBookingCounts` |
| The missing-plan refund returns a session only if a scan took one | `MissingPlanSessionReturnTest`, unit | guard deleted → `unscannedHandsNothingBack` |

A scan is staged in SQL (`status = 'USED'`) rather than by running settlement;
settlement's own half is `QrPackageSettlementTest`.

**Sweeper — `QrCredentialSweeper`**: daily, 30 days' retention when written
(as `AuthSessionSweeper`; a default, not a decision — **the owner set it to 7
days later that day**),
`SchedulerLock` key `qr-credential-purge`. No schema change, no migration.
Deletes REVOKED codes (by `revoked_at`, falling back to `expires_at`) and
ACTIVE codes past expiry. **Keeps, at any age:**

- USED codes — the two queries above read them to know a session was taken.
- Any code a `qr_scan_events` row points at — a foreign key with no cascade,
  and that table's retention is still undecided (§0.2d 4); this does not
  pre-empt it.
- Any code a regenerated one was `rotated_from` — the other foreign key. Freed
  on a later run once the replacement goes.

`QrCredentialPurgeIT` (8), mutation-checked four ways: dropping either
foreign-key exclusion fails with the FK violation — in production that would
fail the whole daily purge as soon as one dead code had been scanned; a cutoff
of `now()` fails `recentlyRevokedSurvives`; letting USED match fails
`usedIsKept`.

**Retention is now 7 days, and the gap below is fixed** — both owner decisions,
later on 2026-09-14; see "Owner decisions closed".

**Found, not fixed — owner decision (since fixed).** A package booking can be cancelled after
its code has been scanned (a client scanned in early), and none of the cancel
code checked — `BookingServiceImpl`, `PackageCancellationServiceImpl`,
`SuspensionCascadeService` — looks at the code. The session the scan took is
never handed back, and on a late cancellation the coach's CONSUME takes a
second one (`PackageCancellationServiceImpl.decide`). Either refuse to cancel a
booking whose code is USED, or return its session on cancel. Four comments that
still said "decremented at completion" now say scan, and two of them name this
gap.

Verified: `./mvnw -Pit verify` **424 unit + 84 integration, 0 failures**.

Uncommitted, backend, on top of the lists above: **new** `QrCredentialSweeper`,
`PackageSessionReservationIT`, `QrCredentialPurgeIT`,
`MissingPlanSessionReturnTest`; `QrCredentialRepository.deleteDeadBefore`,
`QrCredentialService.purgeDead`; comments only in `BookingServiceImpl`,
`ClientPackage`, `PackageCancellationServiceImpl`, `SuspensionCascadeService`.

### The signed-in client pass, and what it fixed (2026-09-14)

**How it was run.** The owner signed in as a client
(`abdelrahmaneldeeb10@gmail.com`, user 31) in their own Chrome on
`localhost:5173` → backend 8080, and Claude drove that browser through Claude
in Chrome — reading and navigating only. Chrome cannot narrow a window below
~500px, so an in-page script loaded each screen into same-origin iframes at
320 / 375 / 430px (they share the sign-in) and measured: page overflow, broken
images, API responses ≥400 (resource timing), console errors, unlabelled
controls, targets under 24px, text contrast (colours resolved through a canvas,
backgrounds composited from the element stack), and Latin text in Arabic mode.
Theme and language were switched through `fitlink-theme` / `fitlink-lang` and
restored afterwards. **24 client screens** — the static routes plus every
in-app link found — in English and Arabic at three widths, and dark at 375.
Pay, class-pay, package-pay, confirm and booking-confirmed were excluded (none
was linked anyway), and nothing was clicked or submitted, so checklist 11–13
remain open.

**Clean from the start:** no horizontal overflow on any screen at any width in
either language, RTL everywhere, dark applied, no broken images, no console
errors, the custom 404 renders. The client's QR pass renders — the first time
it has been seen in a browser.

**Fixed.** Afterwards the 15 affected screens were re-measured the same way:
0 contrast failures in light or dark, 0 targets under 24px, 0 unlabelled
controls.

| Found | Cause | Fix |
|---|---|---|
| My passes: a 200 + 500 pair on every refresh | `QrPassCard` started the draw inside a `setRemaining` updater, which StrictMode runs twice; the two draws race, and the loser's revoke hit `@Version` with nothing mapping it | Frontend: the draw is decided in the interval, behind an in-flight ref, with a 5s back-off after a failure; `MyPasses` guards each first draw. Backend: `QrCredentialService.revokeReplaced` answers the lost race as 409 for package and membership passes. In the browser afterwards: 1 draw at mount, 1 per rotation, all 200 |
| Dark "Online" badge on coach cards, 1.10:1 | `bg-white/90` under `text-ink-900`, which inverts | `bg-surface` (`VenueCard`, `Explore`) |
| Dark teal chips ("Active", "Resolved"), 3.15:1 | dark `--color-surface-tint-2` was `#007378` — the fill itself — under `text-brand` | dark tint-2 → `#004E52`, 5.30:1; fixes every tint-2 chip and icon tile at once |
| Grey chips, Bookings type tab, language toggle, 4.34:1 | `text-ink-500` on `bg-ink-100` | `text-ink-700` (`Badge` gray tone, `MyPackages`, `MyMemberships`, `MyBookings`, `LanguageToggle`), and the edit-profile hints |
| "Issue reported", 3.19:1 | `text-amber-600` | `text-amber-700` — dark maps both to `#FCD34D` |
| Rating counts on card photos, 3.97:1 worst case | `text-white/70` on `bg-black/60` | `text-white/90` |
| Read-only stars: five unnamed, disabled, 14–18px buttons | `StarRating` | read-only is one `role="img"` labelled "Rated N out of 5"; interactive stars are named 24px targets |
| Unlabelled inputs | Explore search; edit-profile coach and gym search | `aria-label` from their placeholder keys |
| Links under 24px tall | "See all", "Refine" ×2, "New code", "View coach profile" | vertical padding, with negative margin where layout mattered |
| 404 had no heading | `<p>` | `<h1>` |
| English in Arabic mode | hard-coded: Referrals share hint, Perks "points", GymDetail "review(s)", MyPackages "with" and the cash hint, the Inquiries link; no `status.DECLINED` | keys in en + ar, with Arabic plural forms for points and reviews |
| Diet / Grocery: "None of your packages include a diet plan." in Arabic | the backend's English sentence was all the day DTO carried | `DietPackageEligibility.Blocked` → `requestBlockedCode` on `DietDayResponse` and `GroceryDayResponse`; the screens translate `client.diet.blocked.*` / `grocery.blocked.*` and fall back to the sentence. **Not yet seen in a browser** — the 8080 backend predates it |

Not bugs: the remaining Latin in Arabic mode is data (coach, gym, tier and
package names — "1 Day" and "1 Session" are names — specialties, a coach's
message); the dispute lookups' empty 404s are `DisputeController` answering
"no dispute"; the `workout-plan` 404 carries a body.

**Deferred by owner decision: client gym areas.** `GET /api/gyms/{id}/areas`
answers the client's gym page with an empty 404. `GymAreaController.list` can
only return 200 or a bodied 404, so this is `OwnershipGuard` refusing the
client, and the section silently stays empty. Owner, 2026-09-14: leave it.

Verified: `./mvnw test` **431 unit, 0 failures** — 5 new in
`DietPackageEligibilityCodeTest`, 2 in `QrPassDrawRaceTest`, both
mutation-checked (removing the try/catch fails both race tests; a swapped code
fails `noDietPackage`). `-Pit verify` **84 integration, 0 failures**, last run
before the Diet code change. Frontend `tsc` 0, `vite build` 0, en/ar key sets
identical modulo Arabic plural forms, call surface unchanged (406).

Uncommitted, on top of the lists above — backend: `QrCredentialService`,
`DietPackageEligibility`, `ClientDietPlanServiceImpl`,
`ClientGroceryListServiceImpl`, `NutritionDtos`, `GroceryDtos`, **new**
`QrPassDrawRaceTest`, `DietPackageEligibilityCodeTest`. Frontend: `QrPassCard`,
`MyPasses`, `StarRating`, `Badge`, `VenueCard`, `CardRating`, `LanguageToggle`,
`RouteFallback`, `index.css`, `types/index.ts`; client `Home`, `Explore`,
`MyBookings`, `MyPackages`, `MyMemberships`, `Inquiries`, `Referrals`, `Perks`,
`GymDetail`, `EditProfile`, `Diet`, `Grocery`; both locale files.

### The signed-in coach pass, and what it fixed (2026-09-14)

**How it was run** — as the client pass, with two changes worth copying. The
owner signed in as a coach (user "Ahmed Tamer") in their own Chrome. The
harness was loaded without pasting it:
`(0, eval)((await import('/tools/ui-audit-harness.js' + '?raw')).default)` —
Vite serves the file, and the eval returns `undefined`, so check
`typeof window.__fl` rather than the return value. Seeded with the 13 static
coach routes plus a 404 path; the crawl added `clients/12/profile` and
`profile?section=certifications&certKind=NUTRITION` — **16 screens** at
320 / 375 / 430 in English and Arabic, and dark at 375. Excluded
`penalty-pay` (a pay screen) and `gyms/:id/tour`. No coach screen writes on
mount (checked in source: every create/delete call sits in a handler), so
nothing else needed excluding. Nothing was clicked.

**Clean from the start:** no horizontal overflow anywhere, RTL everywhere, dark
applied, no broken images, no API errors, no console errors, custom 404.

**Fixed** — then the 11 affected screens were re-measured the same way: 0
contrast failures in light or dark, 0 targets under 24px, 0 unlabelled
controls; Arabic's remaining Latin is data.

| Found | Cause | Fix |
|---|---|---|
| Earnings card on Home and Earnings, 4.21:1 | white `opacity-80` on `#007378` | `opacity-90` |
| Required-field asterisk, 3.76:1 | `text-red-500` in `Fields.tsx` (every required `TextField`) | `text-red-600` — dark maps it to `#FCA5A5` |
| Targets under 24px | "+ Add exercise", "Remove exercise", "Upload a nutrition certification" (Diet plans, Grocery lists), client phone link, certificate View / Remove, Refine (Hiring, Browse clients) | vertical padding, negative margin where layout mattered |
| Unlabelled controls | template exercise name; certificate title and file; portfolio caption and file; Job board specialty, city and rating; Browse clients search | `aria-label` from existing keys |
| English in Arabic mode | trend chart labels `Week 1`… came from `TrendBucketUtil` (also `Mon 14`, `Sep 2026`), and `LineChart` was passed `unit=" EGP"`; Job board "e.g. Alexandria" and "{r}+ stars"; Browse clients printed the raw gender | `useFormat().trendLabel` re-renders the server's labels, `LineChart` takes a `format` using `common.currency.egp` — **gym Revenue shares both and is fixed too**; keys `chart.weekN`, `coach.jobBoard.ratingAtLeast`; `gender.*` |
| Browse clients avatar initial, 4.34:1 | `text-ink-500` on `bg-ink-100` | `text-ink-700` |

Not bugs: "EN" is the language toggle naming English in English (by design);
"Alexandria" on the profile is the coach's free-text city; client and
certificate names are data. The server's trend labels are still English — the
frontend translates the four shapes it knows and passes anything else through.

Uncommitted, frontend: coach `Home`, `Earnings`, `Templates`, `DietPlans`,
`GroceryLists`, `ClientDetail`, `Profile`, `JobBoard`, `BrowseClients`,
`Clients`; gym `Revenue`; components `Fields`, `LineChart`; `lib/format.ts`;
both locale files.

### Owner decisions closed (2026-09-14)

**1. A scanned package booking that is cancelled hands its session back.**
New `ClientPackageService.returnSessionIfScanned(booking)`: a no-op unless the
booking is on a session-count package and its own code is USED; otherwise +1,
capped at what was bought. Called from all three paths that cancel a package
booking — `cancelBooking` (client), `refundForCoachCancellation` (coach) and
`SuspensionCascadeService`. (`CashPaymentService.rejectSession` cancels only
pending-cash bookings, never package ones.) Because the hand-back comes first,
`PackageCancellationServiceImpl.decide` is unchanged: after a late cancel,
RETURN leaves the package whole and CONSUME takes exactly one, scanned or not.
The capped +1 now lives on `ClientPackage.returnOneSession()`, shared with the
missing-plan refund in `PenaltyServiceImpl`, which had its own copy. Scan
points (+5) are not reversed — the decision was about the session.

**2. `qr_credentials` retention is 7 days.** `QrCredentialSweeper.RETENTION_DAYS`
(now public) — USED codes and anything a scan event or a rotation points at are
still kept at any age. `QrCredentialPurgeIT` reads the sweeper's constant and
pins it at 7.

**3. `/coach/browse-clients` is relinked**, from a "Browse clients" link in the
My Clients header, and its findings fixed (table above). It remains the only
caller of `GET /api/clients/search` (COACH_OR_GYM), which lists every client
by name and gender — the owner chose to keep it.

**Tests — 8 new, each mutation-checked** (rule broken, only its IT class run,
file restored and the tree's diff stat compared):

| Rule | Broken how → caught by |
|---|---|
| client cancel hands back | call removed → `clientCancelAfterScanHandsSessionBack`, `lateCancelAfterScanConsumesOnce`, `lateCancelAfterScanReturnedTakesNothing` |
| coach cancel hands back | call removed → `coachCancelAfterScanHandsSessionBack` |
| suspension cascade hands back | call removed → `suspensionCascadeAfterScanHandsSessionBack` |
| only a scanned booking | `existsUsedByBookingId` guard removed → `clientCancelUnscannedReturnsNothing` |
| capped at purchased | cap removed → `handBackCappedAtPurchased` |
| 7-day retention | constant back to 30 → `tenDaysRevokedIsPurged` |

Verified: `./mvnw -Pit verify` **431 unit + 92 integration, 0 failures**.

Uncommitted, backend: `ClientPackage`, `ClientPackageService`,
`ClientPackageServiceImpl`, `BookingServiceImpl`, `SuspensionCascadeService`,
`PenaltyServiceImpl`, `PackageCancellationServiceImpl` (comment),
`QrCredentialSweeper`; tests `PackageSessionReservationIT` (+7),
`QrCredentialPurgeIT` (+1); `frontend-call-surface.json` regenerated (406
triples, no change from the last snapshot).

### The signed-in gym pass, and what it fixed (2026-09-14)

**How it was run** — as the coach pass. The owner signed in as the Gold's Gym
manager. Seeded with the 10 static gym routes, both Coaches tabs
(`?tab=hiring`, `?tab=sessions`) and a 404 path — 13 screens at 320 / 375 /
430 in English and Arabic, and dark at 375 — then a non-roster coach
(`coaches/1`, `coaches/1/bookings`) and a roster coach (`coaches/4`, Patrick
Jane, and its bookings) in runs of their own: **17 screens**. Coach 4's id came
from pressing Bookings on My Coaches — navigation only. Excluded `penalty-pay` and `tour`. No gym screen writes on mount: every
create call sits in a handler, none calls a QR API, and Attendance only reads.
8080 was still the 12:47 process; none of the changes it lacks touches a gym
screen.

**Clean from the start:** overflow, RTL, dark, images, API errors, console
errors, the 404.

| Found | Cause | Fix |
|---|---|---|
| Home's Day / Week / Month pills read `period.DAY`, `period.WEEK`, `period.MONTH` — **in both languages** | `PeriodPills` rendered the key without `t` | `t(periodLabel(p))` |
| Revenue card on Home and Revenue, 4.21:1 | white `opacity-80` on `#007378` | `opacity-90` |
| Browse coaches avatar initial, 4.34:1 | `text-ink-500` on `bg-ink-100` | `text-ink-700`; the same pair on Sessions' "full" chip too |
| Targets under 24px | Refine (Browse coaches), Remove (My coaches), the phone link on a coach's page | vertical padding with negative margin |
| Unlabelled controls | Browse coaches search, city, specialty; My coaches' confirm-cancel ✕, an icon-only button | `aria-label` |
| English in Arabic mode | Memberships "Cash Payments"; Attendance "of" and "N signups"; Browse coaches "· Online available" and "e.g. Alexandria"; Sessions "Locked — within Nh of start"; Packages "N sessions" / "N days access" | existing keys `coach.packages.cashPayments`, `gym.home.signups`, `client.coachDetail.onlineAvailable`, `client.packagePay.sessionCount` / `daysAccess`; new `gym.attendance.of`, `gym.sessions.lockedWithin` |

**Fixed by code, not seen on screen** (this account's data never rendered
them, but they are the same shape as the measured ones): View registrants and
Deactivate (Classes), Deactivate (Packages, Memberships), Browse coaches and
Close (Positions) — all 16px-tall text buttons, now padded.

Not a bug: `coaches/1/bookings` answered `GET /api/bookings/coach/1` with an
empty 404. Coach 1 is not on this gym's roster, OwnershipGuard admits a gym
only to its affiliated coaches (`affiliatedGymOperates`), and the bookings tab
is linked only from My Coaches — the URL was seeded by hand. The harness
counts `coaches/:id` as one pattern, so a roster coach's pages had to be
opened separately.

Also: My Coaches joined specialty names with a hard-coded `', '`; it now uses
`common.listSeparator`, as Browse coaches already did.

Re-measured afterwards — the 12 non-404 screens, plus coach 4's page and
bookings after the phone-link fix: 0 contrast failures in light or dark, 0
targets under 24px, 0 unlabelled controls, coach 4's bookings 200. The remaining Latin in
Arabic is data — coach and gym names, class titles (HIIT), tier names
("1 Day"), specialty names, the city.

Verified: `tsc` 0, `vite build` 0, en/ar key sets identical, call surface
unchanged (406). No backend change, so the 431 + 92 above still stand.

Uncommitted, frontend: gym `Home`, `Revenue`, `BrowseCoaches`, `MyCoaches`,
`CoachDetail`, `Memberships`, `Attendance`, `Sessions`, `Classes`, `Packages`,
`Positions`; both locale files.

### The signed-in admin pass, and what it fixed (2026-09-14)

**How it was run** — as the other three. The owner signed in as admin and had
restarted 8080 at 14:28, from current sources: `target/classes` was rebuilt
two seconds before start, and `javap` shows `QrCredentialSweeper.RETENTION_DAYS
= 7`, so the mutation-check run that last compiled 30 left nothing stale.
Seeded with all 20 static admin routes and a 404 path — **21 screens** at the
three widths, both languages, and dark at 375. No admin screen writes on mount
(approve, reject, create, regenerate, delete and suspend all sit in handlers),
so nothing was excluded. Admin is English-only by owner decision, so the Arabic
readings were ignored.

**Clean from the start:** overflow, broken images, API errors, console
errors, the 404, dark applied.

| Found | Cause | Fix |
|---|---|---|
| Dashboard "Total revenue", 4.21:1 | white `opacity-80` on `#007378` | `opacity-90` |
| Required asterisk on Create Admin, 3.76:1 | `PasswordField` carries its own copy of the marker in `text-red-500` — the `Fields.tsx` fix from the coach pass never reached it. Same copy in `TrainingHistoryEditor` and twice in `RegisterCoach` | `text-red-600` in all four. `PasswordField`'s strength label was also red-500 / amber-500 / teal-600 (3.76 / 2.15 / 3.74:1 on white) → `text-red-600` / `text-amber-700` / `text-brand` |
| Chips at 4.34:1 | `text-ink-500` on `bg-ink-100`: the Documents "All" tab, the QR codes EXPIRED status | `text-ink-700` |
| Targets under 24px | Users: Refine, Suspend account. Documents: View document, Approve, Reject. Specialties: Rename, Deactivate. Session-count options: Edit, Deactivate. Promo codes: Deactivate | vertical padding, negative margin where layout mattered |
| Unlabelled control | the Users search | `aria-label` |

**Fixed by code, not seen on screen** (same shapes, not rendered by this
data): the Users suspend-reason textarea; the inline edit inputs and their
Save / Cancel on Specialties and Session-count options; Loyalty perks'
Deactivate; "Inactive" labels and inactive item names in `text-ink-400`
(2.56:1) → `text-ink-500` on Specialties, Session-count options, Promo codes
and Loyalty perks.

The `PasswordField` and `RegisterCoach` changes also land on the signed-out
screens (login, the three sign-ups, reset password).

Re-measured afterwards, the 9 affected screens: 0 contrast failures in light or
dark, 0 unlabelled controls, and one target still short — Session-count
options' "Edit" was 22px *wide* once it was 32px tall. Horizontal padding
added; measured in the page afterwards at 30×32 (Deactivate 62×32, Reactivate
61×32).

Verified: `tsc` 0, `vite build` 0, no locale or API change.

Uncommitted, frontend: admin `Dashboard`, `Users`, `Documents`, `QrCodes`,
`Specialties`, `SessionCountOptions`, `PromoCodes`, `LoyaltyPerks`; components
`PasswordField`, `TrainingHistoryEditor`; auth `RegisterCoach`.

### Checklist 11–13, admin click-through — view-only presses (2026-09-14)

**How it was run.** Same admin sign-in, owner's Chrome. An inline probe (not
saved to `tools/` yet) loaded each case into a fresh 430px iframe and wrapped
that iframe's `fetch` so any non-GET `/api` call is refused and recorded. It
then pressed only controls that change the view, recording for each press: DOM
change, path, API calls and statuses, toast, `role=alert` text, console errors,
blocked writes. Controls were classified from source first. Suspend account,
Rename and Edit only open a form. "Where you're signed in" only expands, and
sign-out-everywhere sits behind a confirm. **16 cases, 64 presses.** Poll
with an instant read, not an in-page wait: the tab is hidden, Chrome throttles
its timers, and a 25s in-page loop overran the 45s tool limit twice.

**Every press did something; 0 blocked writes, 0 API errors, 0 console
errors.** Covered:
- Dashboard: the period pills (each refetches metrics), the sessions toggle,
  all 19 quick links (each lands on its screen, right heading), Go back, and all
  7 bottom-nav tabs.
- Users: Refine, search, the suspend modal open → Cancel.
- Documents: its tabs and View document.
- QR codes: the four filters, Scan history, both tabs.
- Promo codes: discount type, the scope select, Usage stats.
- The rest: Perks scope, Top performers tabs, the Gym tours gym picker, Create
  Admin show/hide password, Specialties Rename → Cancel, Session-count Edit →
  Cancel.

Doubled GETs are StrictMode.

**Found, and fixed later the same day ("Admin findings fixed"): modals were
invisible to assistive tech, app-wide.** Only `ErrorModal` was a dialog
(`role="alertdialog"`, `aria-modal`, label). These had no role, no
`aria-modal`, no Escape and no focus handling:
- `ConfirmModal` (4 screens)
- `PromptModal` (15; it did autofocus its input)
- `RejectionModal` (2)
- `CertModal` (3)
- 34 hand-rolled `fixed inset-0` overlays: 25 in page files and 9 in shared
  components, the Users suspend modal among them. This note first said 16,
  which counted page files, not overlays.

**Not pressed:** Hero-slide "Replace" opens a file picker. Documents, QR
codes, Reviews, Disputes and Class issues report failures inline and have no
success toast. Their writes are consequential (approvals, refunds,
suspensions, QR codes), and the owner left them out — next section.

### Checklist 11–13, admin writes (2026-09-14)

**Scope the owner approved:** invalid submits, throwaway rows, off-and-on
toggles. Left out unless the owner names test data: approve/reject, dispute
refunds, suspension, QR regenerate/revoke, creating an admin, hero slides, gym
tours. Same probe, except the `fetch` guard let through only each screen's own
create and toggle calls. Every row was checked in `deeebb` afterwards.

| Screen | Blank submit | Bad input | Throwaway create → deactivate | Off → on |
|---|---|---|---|---|
| Specialties | stopped by the browser's required check, no request | whitespace → 400 banner; `Yoga` → 409 banner | specialty 14 → both toasts | Padel Conditioning (4) → both toasts |
| Session-count options | browser check | `8` → 409 banner | option 97 (id 10) → both toasts | — |
| Promo codes | browser check | `VERIFY25` → 409; coach 999999 → 404; discount 0 → 400 | `ZZAUDIT0914` (id 2), expiry 2026-12-31 → both toasts | VERIFY25 → both toasts |
| Loyalty perks | browser check | whitespace name → 400; coach 999999 → 404 | perk 2 → both toasts | — |
| Create Admin | browser check on all three fields | not tried — Claude types no passwords | — | — |

**Left in the database:** four inactive throwaway rows — specialty and perk
`ZZ Audit Test 0914`, promo `ZZAUDIT0914`, session-count option 97. No delete
endpoint exists. Padel Conditioning and VERIFY25 are active again. No bad
input saved a row.

**Found:**
1. **Validation errors read as code**: "name must not be blank",
   "discountValue must be greater than 0.0".
   `GlobalExceptionHandler.handleValidationFailure` joins the field name to the
   default message, and none of the 57 bean-validation constraints (9 files)
   has a message of its own. Any screen that shows `ApiError.message` shows
   this; 66 page files do.
2. **A promo code dies a day early.** The date field sends midnight at the
   *start* of the picked day, `PromoRedemptionServiceImpl` refuses a code once
   `expiresAt` is before now, and the list says "Expires 12/31/2026". VERIFY25
   is the same.
3. **No upper bound on a percentage discount.** `PromoCodeServiceImpl.create`
   accepts 150%. `computeDiscount` clamps to the price, so it means "free",
   not a negative price. Read in source, not tried.
4. The modal semantics above.

**Polling a hidden tab:** in-page waits built on `setTimeout` are throttled
there, and a case took minutes. Waits built on `MessageChannel` are not
throttled.

### Admin findings fixed (2026-09-14)

**Owner decisions, the same day:** validation errors get plain-English
messages in the backend; a promo code's expiry date is its **last valid
day**; fix first, then run the other roles' click-through.

1. **Validation wording (backend).** All 58 bean-validation constraints now
   carry a sentence ("Choose a time slot.", "A discount must be more than
   0."). A grep found 57; the new test found the 58th,
   `PayPenaltyRequest.paymentMethod` in `PenaltyController`.
   `GlobalExceptionHandler.handleValidationFailure` returns the sentences in
   field order, joined by a space, with no field names.
   - **New** `ValidationMessageCoverageTest` scans every class for a
     constraint left on its default message, with a floor of 57 so an empty
     scan cannot pass.
   - `ErrorStatusContractTest` and `RequestValidationIT` now assert the
     sentences.
   - The messages are English, so Arabic screens still get English from the
     server, as with every other server error.
2. **Promo expiry.** The admin form now sends `<date>T23:59:59`; it used to
   send `toISOString()`, the start of the day.
   - **New** `phase_at_promo_expiry_last_valid_day.sql` moves midnight-exact
     expiries to 23:59:59 for codes no client owns. Referral welcome codes
     expire at now() + N days and are untouched.
   - Data only, and re-runnable.
   - **Applied to `deeebb`**: 2 rows (VERIFY25, ZZAUDIT0914), both now
     2026-12-31 23:59:59.
3. **Percentage cap.** `PromoCodeServiceImpl.create` refuses a PERCENTAGE
   discount above 100 with a 400, before any lookup. The form's discount field
   has `max=100` for percentages. **New** `PromoPercentCapTest` (3 tests).
4. **Modals are dialogs.** **New** `components/Dialog.tsx`:
   - `role="dialog"` (or `alertdialog`), `aria-modal`, and `aria-label` from
     the visible title.
   - Focus moves in (an autoFocus field keeps it) and returns to the opener;
     Tab stays inside.
   - Escape calls `onClose`, which is left off where the dialog must be
     answered with a button, or while it is busy.
   - `ErrorModal`, `ConfirmModal`, `PromptModal`, `RejectionModal` and
     `CertModal` use it, and so do all **34** hand-rolled overlays. The earlier
     count of 16 was page files only.
   - `CertModal`'s hard-coded "← Back" is now `common.back`.

**Verified:**
- **Backend tests:** `./mvnw -Pit verify` gives **435 unit + 92 integration,
  0 failures**.
- **Mutation checks:** one background run broke all three rules, then
  restored the files from backups, compared byte for byte:
  - field-name prefix put back → `speaksInSentences` fails
  - cap disabled → `overAHundredPercentRefused` fails
  - one message stripped → `everyConstraintCarriesItsOwnMessage` fails
- **Frontend:** `tsc` 0, `vite build` 0, no `fixed inset-0` overlay left
  outside `Dialog`. Call surface unchanged (no API change).
- **In the owner's Chrome, with writes blocked:**
  - Users suspend modal: dialog role, `aria-modal`, label, focus into the
    reason field, Tab and Shift+Tab wrap, Escape closes, focus returns to
    "Suspend account".
  - QR scan history: a backdrop click closes it, a click inside does not,
    Escape closes it, focus returns to its trigger.
  - Promo codes: 150% is stopped by the browser with no request; a create
    sent `expiresAt: "2026-12-31T23:59:59"` (blocked, nothing saved).
- **Two `Dialog` bugs** were caught by the first browser pass, then fixed and
  re-verified: the opener was recorded after an autoFocus field had already
  moved focus, and `onClick` was declared but never passed through.
- **The new wording, live.** The owner restarted 8080 at 19:33:58, from
  classes compiled 4 seconds earlier. `javap` shows none of the three mutants
  from the mutation run survived into them. From the signed-in client
  session, two requests validation rejects before anything runs:
  - `POST /api/promo-codes/validate` with a blank code →
    `400 Enter a promo code.`
  - `POST /api/bookings` with no slot and no session type →
    `400 Choose a time slot. Choose in person or online.`
  - **Not seen live:** the 400 for a percentage over 100%. It needs an admin
    session; `PromoPercentCapTest` covers it.

**Found, not fixed:** English hard-coded into screens that are shown in
Arabic.
- `ClassRatingPopup`: "Your review will be posted for …", "You've already
  reviewed this gym…", "the gym and {coach}".
- `PendingAssignments`: the assign-coach title joins with a hard-coded
  " for ".

Neither appears until a class ends or a package waits for a coach, so no role
pass saw them.

**Uncommitted, on top of the lists above.**
- **Backend:**
  - `GlobalExceptionHandler`, `PromoCodeServiceImpl`, `PenaltyController`
  - DTOs `BookingDtos`, `HealthDtos`, `LoyaltyDtos`, `MembershipDtos`,
    `PackageDtos`, `PaymentDtos`, `PromoDtos`, `RatingDtos`, `SpecialtyDtos`
  - tests `ErrorStatusContractTest`, `RequestValidationIT`
  - **new** `ValidationMessageCoverageTest`, `PromoPercentCapTest`,
    `phase_at_…sql`
- **Frontend:**
  - **new** `components/Dialog.tsx`
  - components `ErrorModal`, `ConfirmModal`, `PromptModal`, `RejectionModal`,
    `CertModal`, `ClassRatingPopup`, `GymClassPrompt`, `PostSessionPrompt`,
    `PenaltyChargesList`, `NotificationBell`, `RescheduleWidget`,
    `PackageRequestActions`
  - admin `Coaches`, `Documents`, `Disputes`, `PenaltyAppeals`, `Users`,
    `QrCodes`, `PromoCodes`
  - coach `GroceryLists`, `DietPlans`, `MyBookings`
  - gym `PendingAssignments`, `Classes`
  - client `Waitlist`, `CoachDetail`, `MyBookings`, `Health`, `Grocery`,
    `GymDetail`, `Diet`

### Checklist 11–13, client click-through, view-only presses (2026-09-14)

**How it was run.** The owner signed in as the client (user 31) in their own
Chrome. This time the probe was generic rather than hand-written cases:
- Each screen loads in a fresh 430px iframe, with `fetch` wrapped so every
  non-GET `/api` call is refused and recorded.
- Every visible button and tab is pressed, unless its label matches a skip
  list of write verbs.
- Every in-app link is clicked once, from the first screen that shows it.
- A dialog that opens is closed with Escape, and the result recorded.
- Seeds: the 16 static client routes. The crawl added a coach page, a gym
  page, the slot picker and Explore's tabs.
- Excluded: the pay, class-pay, package-pay, booking-confirmed, confirm, tour
  and passes screens.

**An incident, and what to copy from it.**
- **What happened.** The skip list matched "EN" but not the language toggle's
  "العربية" button. Pressing that on Profile set `fitlink-lang` to `ar`, which
  the owner's own tab shares.
- **Consequence.** Every screen after it ran in Arabic, where an English skip
  list recognises nothing: Edit profile, the slot picker, Explore's tabs, a
  coach page and a gym page. On Edit profile the Arabic Save buttons were
  pressed.
- **Why no harm was done.** The `fetch` guard refused all four writes (city,
  goals, the inquiry toggle, save). Nothing reached the server, and the
  language was set back to English at once.
- **The rerun** skips everything inside the `Language` group. After every
  press it checks language and theme, and restores them if either moved.
- **Rules to copy:** skip a control by what it is, not only by its words, and
  keep the write guard on even in a "view-only" run.

**Result: 23 screens, no defects.**
- Every button, tab and link responded, with no console errors. No write was
  attempted, except the Arabic Save presses above.
- The only load errors are the known ones: the dispute lookups answering
  "none" with an empty 404, `workout-plan`'s 404 with a body, and
  `/api/gyms/7/areas` (deferred by the owner).
- Every "no visible effect" entry is either a tab that was already selected,
  or "Go back" in a freshly opened frame with no history.

**Found by reading source during the run:** Edit profile's "Added {name}" and
"{name} is already in your list." toasts are hard-coded English. This is a
third copy finding, alongside the two under "Admin findings fixed".

### Checklist 11–13, client writes (2026-09-14)

**Scope the owner approved:** invalid submits, undoable round-trips, opening
My passes, and anything else except bookings, purchases, payments,
cancellations, ratings, disputes, reschedules, perk and credit redemption,
and signing out. Same probe style; each case let through only its own calls.
Client profile 2 (user 31) was read in `deeebb` before and after.

| Case | Result |
|---|---|
| Health metric, 5 kg / 20 cm | 400 banner "Height must be between 50 and 270 cm. Weight must be between 20 and 500 kg.": the new wording, live on a screen. 0 metrics before and after |
| Health note, blank | stopped by the browser's required check, no request |
| Edit profile | block inquiries → reopen → Save City (unchanged, empty) → Save Fitness Goals (unchanged, none): a toast each time. Inquiries open, city empty, 0 goals, as before |
| Coach 6 → Packages → Buy (not bought) | dialog "Buy this package?"; code ZZNOPE → validate 200 → "Promo code not found."; Escape closes it, focus back on Buy. No purchase call, no redemption |
| My passes | a pass was drawn (a `qr_credentials` row at 19:52:51) and its QR image rendered; one "New code" button |
| Notifications | opening the panel marked all read (200; there were 0 unread). The panel is a labelled dialog; Escape closes it and returns focus to the bell |
| Diet and grocery requests, grocery item tick | not possible for this account: "None of your packages include a diet plan", and no list with items |

**Found and fixed: a dialog opened with focus on a destructive button.**
- **The problem.** `Dialog` focused its first control. The notifications
  panel's first control is "Clear all", so one Enter after opening would have
  deleted every notification.
- **The rule now.** It focuses a control marked `data-autofocus`, or else the
  dialog itself. An autoFocus field (the suspend reason, `PromptModal`'s
  input) still keeps focus.
- **Verified in the browser:** the bell and the buy dialog both open with
  focus on the dialog, and Escape returns focus to what opened it. `tsc` 0,
  `vite build` 0.

**A gap in the probe, to close before the next run.**
- **The gap.** The `fetch` guard is installed after the iframe's `load`
  event, so a request made while a screen mounts escapes it. My passes drew
  its pass unrecorded.
- **Why it was harmless here.** Drawing a pass was approved, and earlier
  source reads found no other screen that writes on mount.
- **The fix for next time.** Install the guard before the app's scripts run:
  poll the iframe until its new document exists, then wrap `fetch`.

**Not done:**
- **Waitlist join and leave:** no full slot to join.
- **Responding to a coach inquiry, connecting Strava or Fitbit:** both act on
  someone else's behalf or outside the app, so they were left for the owner.
- **A workout log:** it would add a permanent entry to the owner's history.

Uncommitted, frontend, on top of the lists above: `components/Dialog.tsx`
(the focus rule).

### Checklist 11–13, coach click-through, view-only presses (2026-09-15)

**How it was run.** The owner signed in as the coach Ahmed Tamer (user 18,
coach profile 1, independent). Same generic probe as the client pass, with
its two lessons applied:
- The `fetch` guard now goes in before the app's scripts run. The probe polls
  the iframe until its new document exists, then wraps `fetch`. All 14 screens
  report the guard in place while the document was still `loading`.
- Controls inside the `Language` group are skipped by container, and language
  and theme are checked and restored after every press. Neither moved.

Seeds were the 12 static coach routes. The crawl added a client's profile
(`clients/12/profile`) and `profile?section=certifications&certKind=NUTRITION`.
Excluded: `penalty-pay`, `tour`, `qr`.

**Result: 14 screens, no defects.**
- No load errors, no console errors, no write on load.
- No pressed control opened a dialog: every dialog opener is behind a skipped
  write label.
- Every flagged item is a false positive: a tab that was already selected
  ("Upcoming", "Open positions"), a control gone after an earlier press on the
  same screen, or "Build a template", which only moves focus to the name
  field.

**Found by reading source: coach package create validates almost nothing.**
- `CoachPackageServiceImpl.save` checks only that a session count or duration
  is present. Price, name and positive counts go unchecked, and a missing
  `packageType` throws inside `PackageType.valueOf` (a 500).
- The form's price field has `min={0}`, so a coach can create a **0 EGP**
  package from the screen today.
- Through the API, a negative price, a blank name, or zero sessions and days
  would also save.
- Not tried, since it would put a live package in front of clients. Whether a
  free package is ever legitimate is the owner's call.

### Checklist 11–13, coach writes (2026-09-15)

**Scope the owner approved:** invalid submits, throwaway and undo, saving
unchanged, and anything else except money and other people. Off-limits:
- cash payment decisions, completing or cancelling bookings, reschedules,
  package cancellation decisions
- declining a client's diet or grocery request, invitation replies, job
  applications, sending inquiries
- penalty pay, redeem or appeal; QR verification
- deleting certificates or portfolio items; signing out

**How it was run.** Same probe, each case letting through only its own calls.
Pricing and working-hours saves were let through only if the request body
exactly matched what was stored. Coach profile 1 was read in `deeebb` before
and after.

**Left out on purpose:**
- **Hard deletes of test data I created** (template delete, slot cancel):
  Claude does not delete data.
- **A throwaway slot:** it would stay live and bookable.
- **Session notes, metric annotations and workout plans:** each touches a
  client's record.

| Case | Result |
|---|---|
| Packages | blank → browser: name and price required; 0 sessions → "must be greater than or equal to 1"; valid → 201 "Package created" |
| Throwaway package | `ZZ Audit Test 0915`, 999 EGP, id 9. The run could not find its Deactivate button: the list sits in the collapsed "Your packages" section, and the probe only opened toggles marked `aria-expanded="false"`. It was live about 2 minutes, then deactivated through the app's own `PATCH /api/packages/9/deactivate` from the coach session (200). Now inactive |
| Workout template | blank name → browser. The throwaway saved (201 "Template created"), **with an exercise whose name is empty** — see findings |
| Diet and grocery templates | not testable: "Diet plans aren't unlocked yet" (no approved nutrition certification) |
| One-off slot 10:00–09:00 | "End time must be after start time.", no request |
| Save Pricing, unchanged | body `1=200, 3=100, 5=50`, as stored → 200 "Pricing saved". The same in the database |
| Save working hours, unchanged | body = the two Monday rows → 200 "Working hours saved — slots generated". The rows were rewritten with new ids and identical values; still 64 future slots, the latest id still 539 |
| Job offers | Open → Blocked: "Profile saved" each time, `block_job_offers` true again |
| Save Profile | disabled, correctly: training history is required and this coach has none; the editor says "Add at least one place — this is what your years of experience are based on." |
| Save Specialties, none picked | disabled; no message says why |
| Notifications | focus on the panel, Escape closes it, focus back on the bell |

**Everything else matched the before snapshot:** bio, city, experience,
minimum notice and workout logging unchanged; packages 1, 2 and 8 untouched;
no specialties.

**Left in the database:** inactive package 9 and workout template
`ZZ Audit Test 0915`. Templates can be deleted since 2026-09-15; removing it is
the owner's call.

**Found — 1 to 4 fixed 2026-09-15 (next section); 5 still open:**
1. **Coach package create validates almost nothing** (above): a 0 EGP package
   can be created from the screen.
2. **Workout templates:**
   - An exercise with a blank name saves: the form doesn't require it, and
     `WorkoutTemplateServiceImpl` checks no names at all.
   - There is no way to delete a workout template.
3. **`CollapsibleSection` has no `aria-expanded` or `aria-controls`**, so a
   screen reader cannot tell an open section from a closed one. It is used
   across every role.
4. **Low: the job-offers toggle can clear a profile.**
   - `handleSetBlockJobOffers` sends the whole profile (bio, city, training
     history, experience) from screen state.
   - Its buttons are not disabled while the profile loads, so a tap in that
     first moment would send empty values.
   - The data rule this guards is the same one that makes training history
     required.
5. **Low: Save Specialties is silently disabled** with nothing picked.

**The probe guard held:** all 14 view-only screens and every write case had
`fetch` wrapped before the app's scripts ran.

### Coach findings fixed (2026-09-15)

The owner said to fix all four.

1. **Package create validates.**
   - `CreateCoachPackageRequest` serves the coach's own create and the gym
     placing one for its coach.
   - Name required, at most 150 characters.
   - Type required and `SESSION_COUNT|TIME_BASED`. A missing type used to be a
     500 from `PackageType.valueOf`.
   - Session count and days must be positive.
   - **Price required and above 0**, at most 8+2 digits (`numeric(10,2)`).
     Decided on the owner's "fix it": a package is always sold, and free
     access is what a 100% promo code is for.
   - Both price fields, coach and gym `Packages`, are `min="0.01"`.
2. **Workout templates.**
   - **Validation.** `CreateTemplateRequest` requires a name and at least one
     exercise, and cascades `@Valid` into `ExerciseItem`: name required (at
     most 150), sets and reps ≥1, rest ≥0, notes at most 500. Names are
     trimmed. The form's exercise name is `required`.
   - **Plans are unchanged.** `ExerciseItem` is shared with workout plans, but
     `CreateWorkoutPlanRequest` does not cascade into it. Not checked:
     whether `BookingWorkoutPlan` can send blank rows.
   - **Delete.** `DELETE /api/coaches/{id}/workout-templates/{templateId}`
     answers 204. Only `template_exercises` references the table (checked in
     `deeebb`), and plans are copies, so no client's plan changes. Each
     template card has a Delete button with a `ConfirmModal`.
   - **`OwnershipGuard` needed a case.** It knew `templateId` only under diet
     and grocery templates and refused anything else, so every delete would
     have been refused. `workoutTemplateOwnedBy` added.
   - **Found while there and fixed: apply-template ignored whose template it
     was.** The id travels in the body, which `OwnershipGuard` never reads,
     and the service used `findById`, so a coach could apply any coach's
     template to their own session. It now goes through `findOwned`, which
     answers 409 "This template doesn't belong to you." as diet templates do.
   - **Copy.** The card's "N exercises" and "Ns rest" were hard-coded English.
     They are now `exerciseCount` (Arabic has all six plural forms) and
     `restShort`.
3. **`CollapsibleSection`**
   - `aria-expanded` added.
   - `aria-controls` via `useId`, set only while open (the panel is not
     rendered when shut). The chevron is `aria-hidden`.
   - Every role gets it. The harness only opened toggles marked
     `aria-expanded="false"`, so a re-run now reaches sections it used to
     skip, such as "Your packages".
4. **Job-offers toggle**
   - **It was worse than recorded.** `updateProfile` writes every field it is
     sent, and the old call sent `trainingHistory: []`. A tap before load
     would have *emptied* training history.
   - **It now sends the stored profile** (`bio`, `city`,
     `experienceDescription`, `minNoticeHours`) with only `blockJobOffers`
     changed, and omits `trainingHistory` so the server leaves it alone.
   - The buttons are disabled until the profile loads.
   - Intended side effect: the toggle no longer saves unsaved edits from the
     Profile form.

**Tests:**
- **New `it/CoachCatalogueIT`, 6 tests:**
  - a free package is 400
  - a package with no type is 400
  - an unnamed exercise is 400, and nothing is saved
  - the owner's delete is 204
  - another coach's delete is 404 (the guard)
  - another coach's apply is 409
- **Support:** `Fixtures.tokenForCoach` and `IntegrationTestBase.delete`
  added.
- **Mutation-checked:** the guard query was loosened, apply put back on
  `findById`, `@Valid` removed, and the price and type constraints removed.
  5 of the 6 failed; the owner's delete is the positive case. Sources were
  restored and recompiled.
- **Full run:** 435 unit + 98 integration, 0 failures. `tsc` and `vite build`
  clean. Call surface 407 (the new DELETE). A `SECURITY_ENDPOINT_AUDIT.md` row
  was added (320 endpoints).

**Not seen in a browser.** Chrome was signed out, and 8080 (started 14:28 on
2026-09-14) predates all of this. After a restart:
- the Delete button and the new messages work
- `ZZ Audit Test 0915` can be deleted from the screen, if the owner wants it
  gone
- `aria-expanded` can be checked on any section

**Still open from the coach pass:** 5, Save Specialties is silently disabled.

**Uncommitted, added by this:**
- **Backend:** `WorkoutDtos`, `WorkoutTemplateController`,
  `WorkoutTemplateService`, `WorkoutTemplateServiceImpl`,
  `AccessLinkRepository`, `OwnershipGuard`, `PackageDtos`,
  `it/support/IntegrationTestBase`, `it/support/Fixtures`,
  `SECURITY_ENDPOINT_AUDIT.md` and `frontend-call-surface.json`. New:
  `it/CoachCatalogueIT`.
- **Frontend:** `components/CollapsibleSection`, `api/workouts`, both locale
  files; coach `Templates`, `Profile` and `Packages`; gym `Packages`.

### Checklist 11–13, gym (2026-09-16)

**Set-up.** The owner signed in as the Gold's Gym manager (user 27, gym 7).
8080 had been restarted at 15:07 that day, so the coach fixes above were live.
The Postgres server on 5434 had not come back after a laptop restart. It is a
Postgres.app server whose data lives in `~/Desktop/Fitlink`. It was started with
`pg_ctl` using the options Postgres.app uses, and recovered cleanly.

**The probe is now a file:** `fitlink--frontend/tools/ui-click-probe.js`. Its
header says how to load and run it. Two things were learned while running it:
- **The owner's tab is hidden during a run,** and Chrome clamps timers in a
  hidden tab. The first run installed the `fetch` guard only once the frame's
  document was `complete`. Every wait now uses `MessageChannel` turns, and
  every screen after that reported `loading`.
- **A scripted `click()` focuses nothing,** so "focus returned after Escape"
  was a false failure. The probe now calls `focus()` before `click()`. With
  that, the bell and the certification dialog both return focus.

**View-only: 15 screens.** The 12 static routes, coach 1's page (from the
crawl), and roster coach 4's page and bookings (seeded).
- No load errors, no console errors, no write on mount.
- Every link lands.
- Refused as intended: `PATCH notifications/read` (Notifications) and
  `PATCH /api/gyms/7` (Auto-assign), which showed "Could not save this
  setting."
- Every "no effect" was a false positive: an already-selected tab, "Go back" in
  a fresh frame, or "Schedule a class" opening a section that was already open.
- An incident: the probe pressed **Dark mode** on Profile, because the skip
  rule matched only the exact label "dark". It put `fitlink-theme` back at
  once, and the owner's tab stayed light. The skip rule now covers
  "dark mode" and "theme".

**Writes.** The owner approved all four tiers "and anything else on the gym
pages". Left out anyway, with the reason:
- **Permanent deletes** (tier Delete, Remove slot, cover photo): Claude does
  not delete data.
- **Money:** redeeming credit.
- **Decisions that land on real people:** cash confirm or reject, removing a
  coach, coach assignments, invitations.
- **Signing out:** it would end the owner's session.

Gym 7 was snapshotted before and after as per-row hashes
(`scratchpad/gymw/snap.sql`).

| Case | Result |
|---|---|
| New membership tier, blank | browser: name and price required |
| New membership tier, **0 EGP** | **201: tier 7 created, free**. Deactivated through the app within a minute. See finding 4 |
| Package for Patrick Jane: blank / 0 EGP / 0 sessions | browser: required / "≥ 0.01" (the 2026-09-15 fix, live) / "≥ 1"; no request |
| Schedule class, end before start | "End time must be after start time.", no request |
| Throwaway class `ZZ Audit Test 0916`, 30 Oct 10–11 | 201, class 16. Auto-assign gave it to Patrick Jane, who got **1 notification** |
| Class 16 capacity 10 → 12 | 200 "Capacity updated" |
| Class 16 capacity **0** | **500 "Something went wrong."** The database kept 12. Finding 3 |
| Deactivate class 16 | dialog "Registered clients will be refunded in full and notified." with focus on the dialog → 200 |
| Post position blank / 0 coaches | browser: required / "≥ 1" |
| Throwaway position | 201, position 1; Close shows a dialog → 204. Live under a minute |
| Edit details, business name blank | browser: required |
| Edit details, Session Pricing, saved unchanged | 200 each; gym row and pricing hashes identical afterwards. The pricing toast says "Profile saved" |
| **Coach Session Payout, Save Split unchanged (50%)** | **empty 404, toast "Request failed with status 404"**. Finding 2 |
| Coach Assignment Manual → Auto-assign | 200 each; `auto_assign_coaches` true again, row hash identical |
| Seat − / + on unbooked slot 457 (coach 4) | 1 → 2 → 1, 200 each, no toast |
| Throwaway package for coach 4, 999 EGP | 201, package 10 → Deactivate → 200 |
| Notifications | marked read (200, 0 unread); focus on the dialog, not on "Clear all" |

**Left in the database:** tier 7 (0 EGP, inactive), class 16 (inactive),
position 1 (closed), package 10 (inactive). Gym 7's 5 notifications are read,
and coach 4 has one notification about class 16.

**Findings — 1–5 fixed the same day (next section); the two in 6 are still open:**
1. **Export PDF is broken, on gym Revenue and coach Earnings.** Both are
   `<a href="/api/…/export">` opening a new tab. Sign-in is a bearer header,
   which a link cannot send, so the server answers 401. Reproduced with a
   header-less fetch. `api/client.ts` already has `requestBlob`, which sends
   the header; the fix is a button that fetches the blob and saves it.
2. **A gym cannot act on its own coach through `/api/gyms/{id}/coaches/{id}/…`.**
   `OwnershipGuard.AFFILIATED_GYM_COACH_ROUTES` names availability,
   working-hours, session-payments, package-clients and packages. It does not
   name `session-share`, so Save Split gets an empty 404. It does not name
   `remove` either, so My Coaches' Remove fails the same way (by code; not
   pressed). The screen also shows the raw status text.
3. **Class capacity 0 answers 500.** `PATCH /api/classes/{id}/slots` takes
   `@RequestParam int totalSlots` with no lower bound, so the failure
   surfaces as an unhandled error instead of a 400.
4. **Membership tier create validates nothing.** `CreateMembershipTierRequest`
   has no constraints, and the price field is `min={0}`, so a gym can create a
   free tier. This is the same gap packages had until 2026-09-15; whether a
   tier may be free is the owner's call.
5. **Unnamed controls the 2026-09-14 layout pass could not see.**
   - The schedule-class form's date, start, end, slots and price `<label>`s
     are not tied to their inputs.
   - The class capacity input has no name.
   - The Sessions seat −/+ are icon-only buttons with no `aria-label`.
6. **Low:**
   - Schedule Class is silently disabled until every field is filled, like
     Save Specialties.
   - The Save Pricing toast says "Profile saved".

**Uncommitted, added by this:** frontend `tools/ui-click-probe.js` (new).

### Gym findings fixed (2026-09-16)

The owner said "fix all five". For tiers: "should cost more than 1".

1. **Export PDF** — a new `components/ExportPdfButton`.
   - It fetches the file through `api.blob` (`requestBlob`, which sends the
     bearer header), then saves it as `revenue-<period>.pdf` /
     `earnings-<period>.pdf`.
   - Failures show a toast: "Could not export the PDF."
   - `gymsApi.revenueExportUrl` and `coachesApi.earningsExportUrl` became
     `exportRevenue` / `exportEarnings`.
   - `tools/extract-call-surface.mjs` now knows `api.blob` as a GET.
     Otherwise both export calls would have silently dropped out of the
     snapshot; the count is still 407.
   - **Seen in the owner's Chrome on 5173,** with the save intercepted so
     nothing was written: a 1,247-byte `application/pdf` came back with no
     errors. Coach Earnings shares the component but was not opened (no coach
     sign-in).
2. **Save Split and Remove coach.**
   - `"session-share"` and `"remove"` are added to
     `OwnershipGuard.AFFILIATED_GYM_COACH_ROUTES`.
   - Checked first: no `/api/coaches/{id}/…` route uses either name, so this
     widens nothing on the coach's own routes.
   - The services already refuse a coach who isn't on that gym's roster.
   - Two new guard unit tests, one each way.
   - `SECURITY_ENDPOINT_AUDIT.md` rows updated.
3. **Class capacity 0.**
   - `updateTotalSlots` refuses anything below 1 with a 400 "A class needs at
     least 1 place." That check runs before the class lookup.
   - Create had the same hole (`int totalSlots`, unchecked), so
     `CreateClassScheduleRequest.totalSlots` is now `@Positive`.
   - The capacity input's `min` is at least 1.
4. **Membership tier validation.** `CreateMembershipTierRequest`:
   - name required, at most 150
   - **price required and more than 1 EGP** (`@DecimalMin("1.00",
     inclusive = false)`), at most 8+2 digits — the owner's rule, stricter
     than a package's "more than 0"
   - duration required and positive
   - description at most 1000

   The form's price is `min="1.01"`.
5. **Names.**
   - The schedule-class form's six labels are tied to their inputs
     (`class-name`, `class-date`, `class-start`, `class-end`, `class-slots`,
     `class-price`).
   - The capacity input is named "Total slots", and its hint is linked with
     `aria-describedby`.
   - The hint was hard-coded English and is now `gym.classes.capacityHint`.
   - The seat −/+ read "Remove a seat" / "Add a seat". All of it is seen in the
     browser.

**Tests:**
- **New `it/GymCatalogueIT`, 7 tests:**
  - a 1 EGP tier is 400, and 1.01 is 201
  - a tier with no name or duration is 400
  - capacity 0 is 400, and the class keeps 10
  - creating a class with 0 places is 400
  - a gym sets its coach's share (200), and removes its coach (200, now
    unaffiliated)
  - another gym is refused both (404), and the coach stays affiliated
- **Support:** `Fixtures.classSchedule` and `IntegrationTestBase.patch`
  added.
- **Mutation-checked:** the two allowlist entries, the capacity check, the
  create `@Positive` and the tier constraints were all removed. 6 of 7 failed;
  the refusal case holds either way. Sources were restored and recompiled.
- **Full run:** 437 unit + 105 integration, 0 failures. `tsc` and `vite build`
  clean.

**Seen live after the owner restarted 8080 (15:52):**
- **Tier at 1 EGP:** the browser stops it at "≥ 1.01". With the form's
  validation turned off, the server answers 400 "A membership tier's price
  must be more than 1 EGP." Nothing was created.
- **Save Split, unchanged 50%:** 200. Its feedback is a two-second "saved"
  state on the button, not a toast.

**Not seen live:**
- **Capacity 0:** the gym has no upcoming class whose capacity can still be
  edited. A new throwaway class would notify Patrick Jane again, so it was not
  made; `GymCatalogueIT` covers the 400 over HTTP.
- **Remove coach:** not pressed, because it would act on a real coach.

**Still open:** the two low items in 6 (Schedule Class silently disabled;
the pricing toast says "Profile saved").

**Uncommitted, added by this:**
- **Backend:** `OwnershipGuard`, `ClassScheduleServiceImpl`, `ScheduleDtos`,
  `MembershipDtos`, `it/support/Fixtures`, `it/support/IntegrationTestBase`,
  `auth/web/OwnershipGuardAffiliatedGymTest`, `SECURITY_ENDPOINT_AUDIT.md`,
  `frontend-call-surface.json`. New: `it/GymCatalogueIT`.
- **Frontend:** `api/gyms`, `api/coaches`, gym `Revenue`, `Classes`,
  `Sessions`, `Memberships`; coach `Earnings`; both locale files;
  `tools/extract-call-surface.mjs`. New: `components/ExportPdfButton`.

### English-copy findings fixed (2026-09-16)

These are the three recorded under "Admin findings fixed" and "Checklist
11–13, client …", plus one more of the same shape found while fixing them:
1. **`ClassRatingPopup`.**
   - "Your review will be posted for …" was entirely English.
   - Its target was an English fragment: "the gym", "the gym and {coach}".
   - "You've already reviewed this gym…" was English too. The popup now uses
     the existing `client.myBookings.reviewSpentGym` /
     `reviewSpentGymAndCoach` whole sentences.
2. **My Bookings' class card (new).**
   - `classReviewEligibility` built the same English fragment.
   - `CardRating` then spliced it into the translated
     `rating.reviewTarget`, so Arabic read "ستُنشر مراجعتك لـ the gym and …".
3. **The fix for 1 and 2:** `reviewTargetNote(t, gym, coachName)` in
   `lib/rating.ts` returns one whole sentence: `rating.reviewForGym`,
   `reviewForGymAndCoach` or `reviewForCoach`. `rating.reviewTarget` is gone.
   `CardRating`'s prop is now `reviewTargetNote`, a finished sentence, and the
   eligibility helper returns `gym` / `coachName` instead of `target`.
4. **`PendingAssignments`.** The assign dialog's label and heading were
   "{Assign a coach} for {package}". They are now
   `gym.assignments.assignCoachFor`.
5. **Edit profile.** "Added {name}" and "{name} is already in your list." are
   now `client.editProfile.added` / `alreadyInList`, in both the coach and
   gym lists.

**Checked:** `tsc` 0, `vite build` 0, en/ar key sets identical (plural
suffixes folded), call surface byte-identical (407). No spliced English is
left in these files.

**Not seen on screen:** each needs data neither signed-in account has — an
ended class to rate, a package waiting for a coach, a client editing their
training history.

**Uncommitted, added by this:** frontend `lib/rating.ts`,
`components/ClassRatingPopup`, `components/CardRating`, client `MyBookings`,
`EditProfile`, gym `PendingAssignments`, both locale files.

### The 19-point checklist, so far

| # | Check | Status |
|---|---|---|
| 1 | Horizontal scroll | PASS on signed-out screens (320px, en + ar), and on all 24 client, 16 coach, 17 gym and 21 admin screens at 320 / 375 / 430 in en + ar (2026-09-14) |
| 2 | Broken links | PASS by code: all 170 literal in-app targets match a route. **Admin clicked through 2026-09-14**: 19 dashboard links, 7 nav tabs, Go back — each lands on its screen. Other roles not yet clicked |
| 3 | Mobile menu | no hamburger. **Admin: all 7 bottom-nav tabs work** (2026-09-14). Other roles: bottom nav shows on each role's root screens only — not yet audited |
| 4 | Favicon | PASS |
| 5 | Page titles | PASS (header screens); role homes and auth screens keep "FitLink" |
| 6 | Meta description | PASS (one, in `index.html`) |
| 7 | Footer links | N/A — no footer |
| 8 | Custom 404 | PASS |
| 9 | Copyright year | N/A — no footer |
| 10 | Image compression | PASS for logo assets. User images are base64 data URLs with no file storage — blocked on R2 (§0.2 item 3) |
| 11–13 | Broken buttons, success and error messages | **Admin: PASS with findings** (2026-09-14). 64 view-only presses all respond; approved writes show success toasts and error banners; blank required fields stop in the browser. Findings: validation wording, promo expiry a day early, no percentage cap, modals without dialog semantics. Admin writes with consequences not pressed. **Client** (2026-09-14) and **coach** (2026-09-15) done; coach's four findings fixed 2026-09-15. **Gym** (2026-09-16) done, and its five findings fixed the same day (Export PDF 401, Save Split / Remove 404, capacity 0 → 500, free membership tier, unnamed controls) |
| 14 | Placeholder / demo text | PASS by code: none in `src` or either locale (`you@example.com` is a deliberate input placeholder); screens not yet read |
| 15 | Unused navigation | By code: My passes had no link (fixed); `/coach/browse-clients` dead since 2026-08-09, relinked from My Clients 2026-09-14 (owner decision) |
| 16 | Mobile overflow | as 1 |
| 17 | Clickable phone | By code: every displayed phone is `tel:` — 5 staff screens, plus coach Invitations (fixed) |
| 18 | Clickable email | By code: `AccountSuspended` and coach Invitations (fixed) are `mailto:`; the rest are the user's own email or admin lists (English-only, left) |
| 19 | Mobile optimisation | All four roles: after the 2026-09-14 fixes, every measured target ≥24px, every control labelled, contrast AA in light and dark |

### Next, in order

1. ~~**Commits** — the owner's call.~~ **Done 2026-09-17**, both repos, pushed the same day.
2. ~~**Restart `backend-verify` (8081)** and check coach sign-up.~~ **Done
   2026-09-12.** Restarted; signed out, `GET /api/gyms/directory` 200 (id, name,
   city only), `/api/gyms/search` still 401, `/api/specialties` and
   `/api/hero-slides` 200, `PUT /api/hero-slides/1` and `/api/admin/specialties`
   401. In the browser on 5175: Yes → "go" → `directory?search=go` 200 →
   Gold's Gym selectable, shows as selected with "Change". No console errors.
3. **The role passes — all four done 2026-09-14** (client, coach, gym, admin;
   sections above). What they could not do is click: checklist 11–13 is the
   next step. Kept as the recipe, because checklist 11–13 needs the same set-up.
   Each needs a signed-in session, and Claude may
   not type passwords, even for local test accounts. What worked:
   - The owner signs in as that role in **their own Chrome** on
     `http://localhost:5173` (Vite proxies `/api` to 8080) and connects Claude
     in Chrome. The Browser pane is a separate browser with no sign-in in it —
     the first attempt looked there and found the welcome screen.
   - Claude opens a tab in its own tab group, loads
     `fitlink--frontend/tools/ui-audit-harness.js` without pasting it —
     `(0, eval)((await import('/tools/ui-audit-harness.js' + '?raw')).default)`,
     then check `typeof window.__fl` (the eval returns nothing) — and
     starts a run **without awaiting it** —
     `window.__flRun = window.__fl.run(['/coach/home', …], { prefix: '/coach/' }); 'started'`
     — polls `__flState`, and reads `__flChunk(0, 5)` onward. The file's header
     has the full instructions and how to read what comes back.
   - Seed the run with the role's routes from `src/router/index.tsx`; the crawl
     adds every in-app link it finds. Exclude anything that writes when it
     opens (read the screens' mount effects first — the client pass found none
     besides pass minting), and verify pass screens on their own: three iframes
     drawing one pass at once race each other.
   - Then look where numbers can't: screenshot the flagged screens, and read
     the source for every finding before calling it a bug.
   - Read and navigate only. Ask before anything that writes.
   - Don't edit files while a run is going: a locale file or a shared
     component makes Vite reload the page and the run dies. Read the results,
     then fix, then re-measure only the affected screens with `cap`.
   - Polls: keep any in-page wait under 45s, or Claude in Chrome times out.
4. **Checklist 11–13, then the final report the prompt asks for.** 11–13 mean
   pressing buttons and submitting forms, which writes — ask the owner before
   each one, and prefer throwaway data. Rows 2 (screens clicked through), 3
   (bottom nav) and 14 (placeholder text read on screen) are also still marked
   "not yet" and fold into the same click-through. The report is the 21-part
   one from the owner's prompt; the per-role sections above are its raw
   material.
5. ~~**Owner decision: a package booking cancelled after its code was
   scanned.**~~ **Done 2026-09-14** — hands the session back; "Owner decisions
   closed" above.
6. ~~**Restart the backends.**~~ **8080 done** — the owner restarted it at
   14:28 on 2026-09-14, on current sources (checked with `javap`). The coach
   and gym passes ran against the older 12:47 process; nothing it lacked
   touches those screens. **8081** (`backend-verify`, started 12:14) still
   predates everything since — restart it if it is used.
7. **Owner decisions still open:** only client gym areas
   (`GET /api/gyms/{id}/areas` refused by `OwnershipGuard`), deferred by the
   owner on 2026-09-14. Retention (7 days) and `/coach/browse-clients`
   (relinked) were decided the same day.

**Left as is, with reasons:** the entry chunk is still over 500KB, mostly both
locale files (233KB) shipped to everyone — loading only the active language risks
a flash of the wrong one on first paint. The Google button renders Arabic
despite `hl=en` in its iframe: that is Google's side (account or region), not
the app.

### Gotchas from this session

- **After a laptop restart the FitLink database is down.** The Postgres.app
  server on 5434 (data in `~/Desktop/Fitlink`) does not start on its own. The
  servers that do start are EDB's on 5432 and Postgres.app's default on 5433,
  and neither holds FitLink. Check with `pg_isready -h localhost -p 5434`.
  Start it from Postgres.app, or turn on its automatic start.
- **Claude in Chrome runs in a hidden tab** (`document.visibilityState` is
  `hidden`), where timers are throttled. Probe code must not wait on
  `setTimeout`; `ui-click-probe.js` uses `MessageChannel` turns. Keep each
  tool call's own wait under 45s.
- The Browser pane being hidden makes screenshots time out; DOM and JS checks
  still work.
- `useToast must be used inside <ToastProvider>` in the console right after
  editing `Icons.tsx` is a Vite hot-reload artefact (Toast re-evaluated with a
  new context). It is gone on a fresh load.
- Viewport emulation is cleared at the end of every turn.
- A memory note claiming admin has no sign-out was wrong and has been corrected;
  §6aa already said so.
- **Two browsers.** The owner's Chrome (Claude in Chrome,
  `mcp__claude-in-chrome__*`) holds the sign-in; the Browser pane
  (`mcp__Claude_Browser__*`) does not. The dev servers on 5173 and 8080 were
  started by the owner outside the session, so `preview_list` shows nothing and
  their logs cannot be read from here. `lsof -iTCP:<port>` and
  `ps -o lstart= -p <pid>` tell you what is running and whether it predates
  your edits.
- **Claude in Chrome's output filter** blocks any result that contains a query
  string or base64-looking text (`[BLOCKED: …]`), and long strings come back
  truncated. Replace `? = &` and return objects, not one JSON string.
- **Resource timing matches more than you meant.** A `/pass` filter also
  caught the `/src/lib/passes.ts` module script and looked like a double draw.
  Print `initiatorType` and the path before concluding.
- **StrictMode is on in dev** (`src/main.tsx`): effects run twice on mount, and
  state updaters run twice. A request started inside a `setState` updater goes
  out twice — that was the pass 500.
- **zsh:** `echo =====` fails (`=word` is command expansion), and an unquoted
  `--include=*.ts` is a glob. Quote both.
- **Maven:** two `./mvnw` runs at once share `target/`; run them in sequence.
- **Editing a locale file mid-run kills the harness.** A JSON change makes Vite
  reload the whole page, which wipes `window.__fl` and `__flState` part-way
  through. Check `fitlink-lang` / `fitlink-theme` afterwards and start the run
  again. A shared component (`PasswordField`) forced a full reload too, so
  don't edit anything mid-run — read the results, then fix.
- **Claude in Chrome's filter also blocks plain paths** that look like base64 —
  `/coach/browse-clients` came back `[BLOCKED]`. `path.split('').join(' ')`
  gets it through.

---

## 0. Where this project actually is

A fitness marketplace (clients / coaches / gyms / admin), Alexandria-only, EGP.
Two repos: a Spring Boot backend and a React frontend (§1).

**The 54-section security-hardening brief is finished — all eight phases.**
There is no "next task" waiting in it. There *is* a next task waiting outside
it: an audit on 2026-09-02 read the packages the brief never opened and found
eleven live defects, three of them exploitable by an ordinary authenticated
client. They are §0.2a. **The nine that were defects are fixed — §6u, §6v, §6w
and §6x. The two that were programmes (10, tests; 11, pagination) are dented,
not closed — §6y is what changed and what did not. A second sweep afterwards
found three more, §0.2b; **all three are now fixed — §6z**, including the one
that was a first-deploy problem rather than a backlog item (no timezone was set
anywhere). A third sweep on 2026-09-03 asked what is built but unreachable and
found three more, §0.2c — **all three now fixed, §6aa**, which also shipped the
first UI the Strava integration has ever had. The 360 tour remains blocked on
file storage.** What each phase closed is §6b–§6t; the
honest summary of what is *verified* versus merely *modelled* is
[SECURITY_REVIEW.md](SECURITY_REVIEW.md), which is the single best thing to read
before touching anything security-shaped.

| Phase | State |
|---|---|
| 1 — critical vulnerabilities | Done (§6b–§6f) |
| 2 — authorization architecture | Done (§6g), and its verification debt is closed for role (§6s) but not for ownership (§0.2) |
| 3 — production blockers | Done (§6h) |
| 4 — money | Done (§6i), including §19 idempotency (§6q) |
| 5 — QR | Done (§6j) |
| 6 — files, tour, SSRF | Done (§6k) except malware scanning, which needs R2 |
| 7 — observability | Done (§6l) |
| 8 — provider abstractions | Done (§6r) — seams and mocks; no vendor integrated, which was the ask |

Off the phase list: an **integration suite** now exists (§6m), and the
frontend's whole call surface is now checked against the role policy on every
build (§6s). What they turned up, counted honestly:

| Found | Where |
|---|---|
| 3 concurrency races | the integration suite (§6m, §6n) |
| 7 role rules naming the wrong party | 2 by opening a screen (§6p), 5 by the call-surface test (§6s) |
| 9 calls refused for something a role rule could not fix | §6t — three root causes, not nine |

The 9 collapse to three: one missing relationship (a coach's employing gym,
which cost six screens), an inquiry whose guards pointed the opposite way to
its own entity, and a button that reported its own presser. Counting symptoms
rather than causes is how "nine defects" would have been the wrong number.

Two shapes are worth carrying into anything you touch here:

- **A rule existing is not a rule being correct.** `RolePolicyCoverageTest`
  asserted every endpoint had one, and stayed green while seven named the
  wrong party. What settles it is the caller, which lives in the other repo —
  §6s is how it was brought here.
- **Two guards that each refuse a different role add up to an endpoint
  reachable by nobody.** Two of these were that — `POST` on
  `/api/health-metrics/*/annotations` and on `/api/coaches/*/inquiries`: not a
  screen refused, an endpoint no account in the system could call. Nothing adds
  the two refusals together, so nothing noticed. Its close cousin is an endpoint
  reachable by the *wrong* party, which is what `PATCH /api/inquiries/*/respond`
  was — both layers agreed, and both were wrong the same way.

### Where to start, by what you are doing

| Doing | Read |
|---|---|
| **Continuing the UI/UX audit (the work in progress)** | **§0.0** first — the corrected brief, what is done, what is next |
| Anything at all | §0.4 traps, §1 setup |
| Fixing a bug rather than adding a feature | **§0.2a** (9 of 11 fixed), **§0.2b** (3, all fixed — §6z), **§0.2c** (3, all fixed — §6aa) |
| **Deciding what to build next** | **§0.2d**'s closing note — a sweep run specifically to answer it. Short version: file storage, then the tour |
| Touching Strava, My Runs or sessions | **§6aa** |
| Touching booking creation, credit or promo codes | §0.2a 1–5 **first** — each of those paths has a known defect in it |
| Deploying for the first time | §0.3 **first** — there is a required staging step — and **§6z A**, because the deployment must now set `TZ` or the instance refuses to boot |
| Wiring Paymob | [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md), then §6r |
| Wiring email, SMS or file storage | §6r, then `com.example.fitlink.provider` |
| Touching money, escrow or refunds | §3a, §6i, §6n, and §0.2a 2 — balances are not lock-protected |
| Touching bookings, slots or purchases | §6m, §6n, §6o |
| Adding an endpoint | §6g, §0.4 — it 403s until you add a role rule, and 404s until ownership admits the caller |
| Changing what a screen calls | §6s — regenerate the call surface, or CI fails |
| Anything authorization-shaped | §6s, §6t, then [AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md) |
| A schema change | §2 "Provisioning a fresh database" |
| Security review or audit | [SECURITY_REVIEW.md](SECURITY_REVIEW.md) |

---

## 0.1 State as of 2026-09-02 — read before you run anything

**As of 2026-09-02 both repos were committed, clean and pushed.** The §0.0
work that followed was committed and pushed on 2026-09-17. They are two branches of one
GitHub repository (`abdelrahman-eldeeb/fitlink`), not two repositories —
`backend` and `frontend` — so a push goes to the same remote from either
working copy.

| Repo | Branch | Head |
|---|---|---|
| backend | `backend` | the §6s/§6t authorization work |
| frontend | `frontend` | the call-surface extractor, and the coach's dispute button removed |

Heads are deliberately described rather than named: a pinned SHA in this table
is wrong the first time anyone commits, and `git log --oneline -1` is right
every time.

**Tests: 461 unit + 131 integration, 0 failures** (as of 2026-09-17, committed). The audit accounts for 29 of
the integration tests and 54 of the unit tests — §6u through §6aa.

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw test          # ~10s, no database
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -Pit verify   # adds the 32 ITs
```

**There is CI now** — three workflows, all green as of 2026-09-02, and this
repository had none before that day:

| Branch | Workflow | What it asks |
|---|---|---|
| `backend` | `build.yml` | `unit` (JDK only) and `integration` (Postgres 18 service) |
| `frontend` | `build.yml` | does it compile — `npm run build` is `tsc && vite build` |
| `frontend` | `call-surface.yml` | is the snapshot the backend tests against still current (§6s) |

The integration job brings up the service, loads the baseline into it and points
the suite there with `SPRING_DATASOURCE_URL`. An environment variable outranks a
classpath properties file, which is why `application-it.properties` can keep
naming the local port 5434 without knowing CI exists. The catalog is still
called `fitlink_it`, because `IntegrationTestBase` refuses anything else.

Because the two branches check each other, **push `backend` before `frontend`**
when a change touches both — the other order leaves the call-surface job
comparing against a snapshot that has not landed.

A green *frontend* build is a weak signal: no tests exist, `noUnusedLocals` is
off so dead code compiles, and nothing renders a component. The checks with
teeth for those screens are on the backend branch.

`gh` is authenticated as `abdelrahman-eldeeb` on this machine, so
`gh run list` and `gh run view <id> --log` work directly. The repository is
private, so nothing about it is readable without that.

`./mvnw test` needs no database and that property is worth protecting: Surefire
does not match `*IT.java`, and Failsafe exists only inside the `it` profile. It
also needs no `application-local.properties` — that import is `optional:`, and
the CI unit job is the standing proof, since a fresh checkout never has the
file.

**Two databases on the local Postgres (port 5434, user `postgres`):**

| Database | What it is | Migrations |
|---|---|---|
| `deeebb` | the dev database, has real data | through `phase_as` (`phase_ar` + `phase_as` applied 2026-09-14, §0.0) |
| `fitlink_it` | throwaway, for the integration suite | through `phase_as` (schema only; `phase_ar` is data and the suite truncates) |

`fitlink_it` already exists on this machine. A fresh checkout provisions it
once — Docker is not running here, so there is no Testcontainers:

```bash
PGPASSWORD=<local pw> createdb -h localhost -p 5434 -U postgres fitlink_it
PGPASSWORD=<local pw> psql -h localhost -p 5434 -U postgres -d fitlink_it \
    -v ON_ERROR_STOP=1 -f src/main/resources/db/baseline_2026_09_25.sql
```

The suite truncates every table between tests, so it never needs recreating —
and it **refuses to run against any database not called `fitlink_it`**, because
truncating 80 tables in `deeebb` by accident is a bad afternoon.

**`phase_aq` was applied to both databases on 2026-09-03** — 82 foreign-key
indexes, no schema change beyond that (§6z B). The baseline was hand-patched to
carry it and re-verified the way §2 asks: restored into an empty database and
diffed against the phase-built one. Both hold 277 indexes and 702 columns
across 80 tables, and the two lists are byte-identical — the four cosmetic
CHECK-constraint differences noted below are in constraint text, which this
diff does not cover and `phase_aq` does not touch.

**Four migrations were applied to `deeebb` on 2026-09-02** — `phase_am`
(package delivery mode), `phase_an` (idempotency keys), `phase_ao` (provider
events) and `phase_ap` (promo redemption limits, §6u). Any *other* environment
still needs them. The baseline carries all four; `phase_ap` was hand-patched
into it rather than regenerated, because a fresh `pg_dump` rewrites 500-odd
unrelated lines of CHECK-constraint spelling and buries a two-column change.

Re-verified the way §2 asks: the baseline was restored into an empty database
and diffed against the phase-built one. The promo tables match exactly.

> **Correction to what this paragraph used to claim.** It said the two were
> "columns, indexes and constraints identical". They are not quite — there are
> **four pre-existing cosmetic differences**, none of them from `phase_ap`: one
> column ordering in `coach_packages`, and three CHECK constraints in
> `coach_packages`, `idempotency_keys` and `provider_events` that Postgres
> stores as different-but-equivalent expression trees depending on whether they
> were parsed from the phase file's spelling or the baseline's. Semantically
> identical, cosmetically not, and worth knowing before someone diffs the two
> and thinks the schema has drifted.

**Test accounts left in `deeebb`** by the UI verification in §6p. Additive,
easy to spot, delete when they stop being useful:

| | |
|---|---|
| coach | `delivery-verify-coach@example.test` (user 44, coach_profile 6, approved by hand) |
| client | `delivery-verify-client@example.test` (user 45, client_profile 12) |
| data | coach_packages 7 and 8, client_packages 5 and 6, slots 499/500, bookings 20/21, and two `provider_events` rows from a live webhook check |

Both passwords are `VerifyPass123!`.

---

## 0.2 What is genuinely open

Nothing here is half-finished; these are things not started, in rough order of
what would bite first.

1. **Ownership has no equivalent of §6s.** The nine calls that test could see
   but not settle are fixed (§6t), and finding them took reading every one by
   hand. `FrontendCallSurfaceTest` stops at role by design; nothing walks the
   frontend's calls through `OwnershipGuard` the way it walks them through
   `RolePolicy`. The obstacle is that ownership needs a database and a
   relationship, so the equivalent belongs in the integration suite — which is
   where `OwnershipRelationshipIT` now puts the individual rules, one at a
   time, rather than the whole surface at once. A live example, found by the
   client browser pass (§0.0): the client's gym page calls
   `GET /api/gyms/{id}/areas` and gets an empty 404 — deferred by the owner,
   2026-09-14.
2. **No payment provider.** The seam is built and the webhook is proven against
   a mock (§6r); no money has ever moved.
   [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md) §4 names
   the two decisions to make deliberately rather than discover.
3. **No file storage.** Certificates and ID documents are client-supplied URL
   strings; admin review approves a link, not a file. Malware scanning is
   impossible until R2 exists. `StorageProvider` is the seam;
   [FILE_SECURITY.md](FILE_SECURITY.md) §4 is the design.
4. **Password reset cannot complete**, by design (§6d) and now one
   `EmailProvider` implementation away (§6r).
5. **Rate limiting is in-memory and per-instance.** Correct on one instance,
   worthless on two. Needs Redis before scaling out.
6. **Four tables grow unbounded.** `idempotency_keys` and `provider_events`
   (both have a `created_at` index ready), plus `notifications` and
   `qr_scan_events`, which §0.2d added to the list. `auth_sessions` and
   `oauth_states` were on it and are now swept (§6aa), and so, since
   2026-09-14, is `qr_credentials`, which rotating passes made fast-growing (§0.0) — `AuthSessionSweeper` is
   the nineteen-line pattern to copy. Note `qr_scan_events` is an audit trail
   and may deserve keeping; decide it rather than defaulting to it.
7. **The audit trail is log lines**, not rows — durable once a deployment ships
   logs somewhere retained, but with no table and no tamper-evidence.
8. **§5's debt is still live**: destroyed dev password hashes, duplicated rate
   limiters.


---

## 0.2a Defects found by audit, 2026-09-02 — 9 of 11 fixed

§0.2 is work *not started*. This section is different: it is a list of things
that are **wrong in code that already shipped**, found by reading the packages
the eight-phase security brief never looked at. The brief hardened the
perimeter — who may call what, and whether money is conserved once it is
inside the ledger. It did not ask **where the numbers come from** or **what two
requests do to the same row at the same time outside the paths it happened to
lock.** That is where all of this lives.

Every item below was found by reading the code, and is cited to the line.
**None was reproduced by running an exploit or a race**, and that distinction
is the same one [SECURITY_REVIEW.md](SECURITY_REVIEW.md) draws — treat these as
*read and traced*, not as *demonstrated*. Where a claim rests on the absence of
something (no lock, no constraint, no annotation), the absence was checked
directly.

Ordered by what would cost most if it went to production unchanged.

**Five are fixed, all on 2026-09-02: the three an ordinary authenticated
client could exploit (§6u) and the two lost-update races on the balance ledger
(§6v).** They are left in place below rather than deleted, because the
description of a defect is the only thing that explains why the code guards
against it; each now says what closed it. Findings 6–11 are untouched.

> **Finding 2 was upgraded from *traced* to *reproduced* along the way.** The
> preamble above says nothing here was demonstrated. That is no longer true of
> 2: `BalanceLostUpdateIT` shows a coach owed 400.00 receiving 200.00 against
> the unfixed code. The rest of the open findings are still read-and-traced.

| # | State |
|---|---|
| 1 booking price | **Fixed** — §6u |
| 2 balances unlocked | **Fixed** — §6v |
| 3 credit double-spend | **Fixed** — §6u |
| 4 loyalty points | **Fixed** — §6v |
| 5 promo redemption | **Fixed** — §6u, migration `phase_ap` |
| 6 no bean validation | **Fixed** — §6x |
| 7 409 for bad input | **Fixed** — §6x |
| 8 scheduler lock | **Fixed** — §6w, without needing Redis |
| 9 auto-completion stall | **Fixed** — §6w |
| 10 perimeter-only tests | Open, dented — §6y. 14 of 33 packages, was 10 |
| 11 no pagination | Open, dented — §6y. The three that grow forever are bounded |

### 1. A client sets the price they pay for a booking — FIXED (§6u)

**`booking/dto/BookingDtos.java:55`, `booking/service/BookingServiceImpl.java:156,235,252`.**

`CreateBookingRequest` carries a `price` field, and the server never checks it
against anything. That number becomes `booking.price`, which is what
`recordSessionPayment` splits between the coach and the gym, and what
`BookingServiceImpl:252` subtracts from the client's credit balance. An
authenticated client posting `{"price": 1}` books a 500 EGP session for 1 EGP;
posting a negative price *credits* them, because line 252 subtracts it.

The authoritative price exists and is one call away: `SessionPricingResolver`
resolves the coach's own `CoachSessionPricing.priceEgp`, falling back to their
gym's. `BookingServiceImpl` simply never consults it.

What makes this an oversight rather than a decision is that **booking is the
only purchase path that behaves this way.** Every sibling reads the price off
the server-side entity:

| Path | Price comes from |
|---|---|
| package purchase | `ClientPackageServiceImpl:104` — `coachPackage.getPrice()` |
| membership purchase | `ClientMembershipServiceImpl:88` — `tier.getPrice()` |
| class registration | `ClassRegistrationServiceImpl:134` — `classSchedule.getPriceEgp()` |
| **booking** | **`request.price()`** |

It also bites without an attacker. The frontend looks the price up and echoes
it back, and `ConfirmBooking.tsx:183` sends `price: price ?? 0` — so a failed
or slow price lookup books the session **free**, silently, with the coach paid
nothing. And an omitted `price` on the credit path is an NPE at line 156
(`compareTo(null)`), which the catch-all turns into a 500.

Fix: resolve the price server-side from the slot's coach and delivery mode, and
either drop the request field or accept it only as a client-side estimate to
compare against and reject on mismatch.

### 2. Coach, gym and client credit balances have no lost-update protection — FIXED (§6v)

**`payment/service/EarningsCreditService.java:53–82`, and ~20 further
`setCreditBalance` sites across `penalty`, `booking`, `schedule`.**

`creditCoach`, `creditGym`, `debitCoach` and `debitGym` are each a plain
read-modify-write on an entity the *caller* loaded with `findById`. There is no
row lock and no `@Version` — the only `@Version` in the whole application is on
`QrCredential:136`. Two payments settling for the same coach at the same moment
both read the same starting balance and one credit is lost.

The sharpest evidence that this is a gap rather than a judgement call is in the
same file. `movePlatform` (line 111) takes `lockSingleton()` and its javadoc
says why: *"Without it the balance is a lost-update waiting to happen."* The
platform's balance got the lock. The coach's and the gym's — the two that hold
money somebody actually withdraws — did not.

**`EscrowReleaseConcurrencyIT` does not cover this, and it is worth being
precise about why.** It races eight releases of *one* payment, and the lock
that makes it pass is `findByBookingIdForUpdate` on the **payment row**. Two
*different* payments crediting the same coach never touch the same payment row,
so nothing serialises them. The suite proves the money is conserved per
payment; nothing proves it is conserved per balance.

### 3. Paying for a booking with credit is a double-spend — FIXED (§6u)

**`booking/service/BookingServiceImpl.java:70, 156, 252`.**

The client is loaded at line 70 with a plain `findById`. Sufficiency is checked
at 156, the balance is decremented at 252, and the only lock taken in between
is `findByIdForUpdate` on the **slot** (line 84). Two concurrent credit-paid
bookings of *two different slots* by the same client take two different slot
locks, both read the same balance, and both pass the check. A client with 100
EGP books two 100 EGP sessions and ends at 0 rather than −100.

`ClientProfileRepository.findByIdForUpdate` **already exists** and
`ClientMembershipServiceImpl:53` already uses it against exactly this shape,
with the comment *"both slip through."* Booking did not get the same
treatment. One-line fix.

### 4. Loyalty points have the same shape, twice — FIXED (§6v)

**`loyalty/service/LoyaltyPerkServiceImpl.java:107–130`.**

`redeem` reads `client.getLoyaltyPoints()`, compares it to the perk's cost, and
writes the difference back — no lock, so two concurrent redemptions of a
500-point perk by a client holding 500 points both succeed. Points buy real
perks, so this is money-shaped even though it is not in the money package.

The perk's own `redemptionLimit` (line 113) is the same check-then-act:
`countByPerkId` then insert, with nothing in the schema to catch the loser.

Separately and latent: `LoyaltyPointsServiceImpl.awardForGymEntry` (line 58) is
the only one of the five award methods with **no `@Transactional`**. It is not
biting today — its single caller, `QrSettlementService.settleMembershipEntry`,
runs inside `settle`'s transaction — but `award()` reads `client.getUser()`, a
lazy association, so the first caller that reaches it outside a transaction
gets a `LazyInitializationException`. That is the §4 trap, pre-loaded.

### 5. A single-use promo code can be redeemed twice — FIXED (§6u)

**`promo/service/PromoRedemptionServiceImpl.java:117`, and the schema at
`baseline_2026_08_30.sql:2338`.**

`checkEligible` guards `singleUse` with `existsByPromoCodeId(...)` and then
`redeem` inserts. `promo_code_redemptions` has a primary key and two foreign
keys and **no unique constraint of any kind**, so nothing catches the loser of
that race. This is precisely the pattern the integration suite was built to
find — `DuplicatePurchaseConcurrencyIT` is the same bug in a different table —
and promo codes were never put through it.

Two further gaps in the same file, both by omission rather than by race:

- **There is no redemption cap and no per-client cap.** `PromoCode` has
  `singleUse` and nothing else. A code that is not single-use can be redeemed
  by the same client on every booking they ever make, forever, until somebody
  notices and deactivates it.
- `singleUse` means *once across the whole platform*, not *once per client* —
  `existsByPromoCodeId` takes no client argument. For a `CLIENT`-scoped welcome
  code that is fine, because the scope check pins the owner. For any other
  scope it is probably not what "single use" was meant to mean.

*(Checked and cleared: the obvious NPE — a `COACH`-scoped code with a null
coach — cannot happen. `chk_promo_codes_scope_fields` in the schema requires
the matching column for every scope. The schema is doing real work here; it is
only redemption uniqueness that is missing.)*

### 6. Nothing validates a request body — FIXED (§6x)

**109 `@RequestBody` parameters. Zero `@Valid`. Zero constraint annotations
anywhere in `src/main/java`.**

`spring-boot-starter-validation` **is a declared dependency** (`pom.xml:55`)
and is used by nothing. Validation is instead hand-written per method, which
means it is as complete as whoever wrote that method remembered to make it —
`HealthMetricServiceImpl:45` checks that weight and height are present, and
nothing anywhere checks that weight is a plausible number. `GlobalExceptionHandler`
has no `MethodArgumentNotValidException` handler, which is consistent: nothing
has ever thrown one.

This is the common root of finding 1's NPE and of most of what an input-fuzzing
pass would turn up. The starter being already on the classpath makes the fix
purely additive.

### 7. Malformed input answers 409, not 400 — FIXED (§6x)

**31 sites**, e.g. `HealthMetricServiceImpl:45`, `RegistrationValidator:64,68`,
`CoachPackageServiceImpl:111,114`, `SpecialtyServiceImpl:41`.

`ConflictException` maps to HTTP 409, and these throw it for *"weightKg and
heightCm are required"* and the like. A client cannot distinguish "you sent
nothing" from "that slot is already taken" — both arrive as 409 — so no caller
can retry correctly, and the frontend cannot tell the user which of the two
happened. A `BadRequestException` → 400 already has a home in the handler
(`IllegalArgumentException` maps there); these sites just need to use it.

### 8. Eight schedulers, no distributed lock — FIXED (§6w)

**`FitlinkApplication:8` plus eight `@Scheduled(fixedRate = …)` components.**

> **Correction:** this section originally said *nine*. There are eight —
> `grep -rn "@Scheduled" src/main/java | wc -l` says so. Counted from a
> half-remembered list rather than the grep that produced every other number in
> this audit, which is exactly the mistake §0 warns about two sections earlier.

Every one runs on every instance. On two instances, cash payments auto-confirm
twice, suspensions lift twice, bookings auto-complete twice. Several are
idempotent by construction and survive it; `CashPaymentAutoConfirmScheduler`
and `BookingAutoCompletionScheduler` reach the money paths, and combined with
finding 2 that is where a doubled run stops being harmless.

This is the same shape as the per-instance rate limiter already named in §0.2.5
and §5.3. It turned out **not** to need the same answer: a Postgres advisory
lock closed it in one class with no new infrastructure and no migration (§6w).
The rate limiter still wants Redis, because it needs shared *counters* rather
than shared *exclusion*, and Postgres gives the second away for free.

### 9. One bad booking stalls auto-completion for everybody — FIXED (§6w)

**`booking/service/BookingAutoCompletionScheduler.java:31–35`.**

The loop calls `bookingService.completeBooking(...)` with no try/catch. One
booking that throws — a status changed underneath it, a settlement that cannot
resolve — aborts the run, and because the sweep re-selects the same overdue
rows every five minutes, it aborts **every** subsequent run at the same row.
Auto-completion stops permanently for every booking behind it, and the only
symptom is a stack trace every five minutes.

Its sibling `ClassAttendanceAutoCompletionScheduler:41–52` has exactly this
guard, with a comment spelling out the reason: *"doesn't abort the run and
strand every candidate behind it until someone notices."* The lesson was
learned once and applied to one of the two files. Copy it across.

### 10. The tests are all perimeter — DENTED (§6y), still open

**38 test classes. Every one of them is auth, ownership, money, QR, or
concurrency.**

The 340 unit + 32 integration figure in §0.1 is real, and it is worth knowing
what it is 340 tests *of*. Ten of the 33 packages have any test at all. These
have none:

`nutrition` (45 files — the largest package in the app), `rating` (25),
`workout` (24), `gym` (24), `pkg` (22), `schedule` (15), `sessiontype` (14),
`promo` (14), `reporting` (12), `admin` (12), `membership` (11), `loyalty` (9),
`health` (16), `invitation`, `inquiry`, `classissue`, `specialty`, `referral`,
`portfolio`, `appeal`, `reschedule`, `workinghours`, `certification`.

Nothing tests that a booking can be made, a package bought, a class scheduled,
a rating submitted, or a diet plan written. The perimeter is well defended and
nobody has checked the building is standing up. Note that findings 4 and 5 are
both in packages on that list, and both are the *same bug* the tested packages
already have a suite for — which is the argument for the list mattering.

### 11. No pagination anywhere — DENTED (§6y), still open

56 controllers, 4 references to `Pageable` in the whole application. Every list
endpoint returns the full result set. Fine at current data volumes and not fine
later; worth knowing before the first real dataset rather than after.

### If you only fix some of these

~~1, 3 and 5 are exploitable by an ordinary authenticated client today and are
small, local fixes.~~ **Done — §6u.** ~~2 is the largest and needs a decision (row lock versus
`@Version` versus a real ledger table) rather than a patch.~~ **Done — §6v, and
the answer was neither: a delta for plain movement, a row lock only where the
new balance depends on the old.** ~~9 is five lines.~~ **Done — §6w, and it was
five lines.**
~~6 and 7 are broad but mechanical and are what remains worth doing.~~ **Done —
§6x.** ~~8 is already inside the Redis decision in §0.2.5.~~ **Done — §6w, and it
did not need Redis after all.** 10 and 11 are programmes of work rather than
fixes, and are now dented rather than closed — §6y says exactly how far.

Nothing in this list touches the 360 tour.


---

## 0.2b A second sweep, 2026-09-02 — three more, **all three fixed 2026-09-03 (§6z)**

§0.2a came from reading the packages the security brief never opened. This came
from asking a different question afterwards: not *what does this code do wrong*
but *what does it never say at all*. Three things, in order of when they bite.

Same honesty rule as §0.2a: each was found by reading and confirmed by a command
named below. **All three were fixed on 2026-09-03 — the work, the measurements
and what each fix does *not* buy are §6z.** The diagnosis below is kept as
written, in the present tense it was written in, because it records why each one
mattered; the counts in it (150, 82, three `JOIN FETCH`es) are what was true
before the fix, not now.

### A. Nothing anywhere sets a timezone — this bites on the first deploy

**150 `LocalDateTime.now()` / `LocalDate.now()` calls. 105
`timestamp without time zone` columns. Zero references to `ZoneId`,
`spring.jackson.time-zone`, `hibernate.jdbc.time_zone`, or a `TZ` in any
properties file, workflow or deployment descriptor.**

```bash
grep -rn "LocalDateTime.now()\|LocalDate.now()" src/main/java | wc -l   # 150
grep -rn "time-zone\|timezone" src/main/resources/*.properties          # nothing
```

The system is internally consistent *as long as the JVM's default zone never
changes*. That is the whole problem — nothing states what it should be, so
nothing can be wrong until it silently is:

- **Deploying to a UTC host** — which is the default nearly everywhere — moves
  every "now" 2 or 3 hours relative to the times already in `deeebb`. A booking
  stored as 18:00 stays 18:00, but "is it within two hours of now" is suddenly
  answered in a different zone. Penalty windows, the 4-hour reminder, the
  30-minute auto-completion cutoff, QR expiry and the cash-confirm window all
  compare a stored `LocalDateTime` against `now()`.
- **Egypt observes DST again** (reintroduced 2023, late April to late October).
  Twice a year one local hour does not exist and one happens twice. A slot in
  that hour is unbookable or double-bookable, and a "two hours before" window
  is three hours or one.
- **Two instances in different zones** disagree about every one of the above,
  and now that §6w means only one of them runs each scheduled job, *which*
  instance wins decides what the cutoff was.

`ProductionSafetyCheck` refuses to boot on five misconfigurations and does not
check this one, which makes it the obvious place to put the guard.

**This belongs with §0.3's "before the first deployment" note, not on a backlog.**
The cheap fix is to pin the zone explicitly (`TZ=Africa/Cairo` plus
`spring.jackson.time-zone`, or move to `Instant`/`timestamptz` for anything
compared against `now()`) and to have `ProductionSafetyCheck` refuse to start
without it. Pinning is a one-line change; the `timestamptz` migration is not,
and is the better answer if this ever serves a second city.

### B. Half the foreign keys have no index

**82 of 159 single-column foreign keys are unindexed.** Postgres indexes a
primary key automatically and a foreign key never.

```sql
SELECT count(*) FROM pg_constraint c
WHERE c.contype='f' AND array_length(c.conkey,1)=1
AND NOT EXISTS (SELECT 1 FROM pg_index i
                WHERE i.indrelid=c.conrelid AND i.indkey[0]=c.conkey[1]);   -- 82
```

Not theoretical, and not only a delete-time cost. `coach_ratings.coach_profile_id`
is unindexed, and it is how a coach's ratings are listed on their public profile:

```
EXPLAIN SELECT * FROM coach_ratings WHERE coach_profile_id = 1;
  Seq Scan on coach_ratings  (cost=0.00..11.50 rows=1 width=604)
```

93 queries in `src/main/java` filter on one of these columns. Others on the
list are `client_packages.client_profile_id`, `client_memberships.client_profile_id`,
`coach_packages.coach_profile_id`, `coach_inquiries.coach_profile_id` — every
one of them a "list mine" screen.

Cheap to fix and safe: one migration of `CREATE INDEX` statements, no code
change. Worth doing before the data arrives rather than after, because the
symptom is a gradual slowdown nobody can date.

### C. Every list endpoint is an N+1

`BookingServiceImpl.toResponse` walks `getClient()`, `getCoach()`,
`getAvailabilitySlot()` and `getAffiliatedGym()` — four lazy associations, per
row. The whole application contains **three** `JOIN FETCH`es and no
`hibernate.default_batch_fetch_size`, so a list of N bookings is N×4 extra
queries.

§6y's page size of 200 caps the blast radius at roughly 800 queries per request
rather than unbounded, which is why it is worth doing first — but capping a bad
query is not fixing it. The fix is a `default_batch_fetch_size` (one line,
turns N queries into N/size) or `@EntityGraph` on the list queries (exact, more
work). The one-line version is the right first move.

> These three compound with each other and with §0.2a 11 in a specific way
> worth naming: an unindexed FK makes each of the N+1's queries a sequential
> scan, on an endpoint that used to return every row. Any one of them alone is
> survivable. Together they are why the first busy week would be the one that
> hurts.

### Confirmed still open, not new

- **§5.1 — three rate limiters.** `common/util/RateLimiter`,
  `qr/service/QrRateLimiter` and `auth/service/LoginRateLimiter` all still
  exist. Unchanged since it was written down.
- **§0.2.6 — `idempotency_keys` and `provider_events` still grow unbounded.**
  Nothing sweeps either; `IdempotencyService`'s own javadoc says so.
- **The frontend still has no tests of any kind.** Unchanged.

### What was checked and found clean

Worth recording so nobody re-checks: `spring.jpa.open-in-view=false` is set
(non-default, and correct — it is what stops lazy loading silently working
outside a transaction). No entity uses Lombok `@Data`, `@EqualsAndHashCode` or
`@ToString`, so none of the usual JPA identity and lazy-toString traps apply.
No credentials, tokens or email addresses are written to the log. Money
arithmetic is `BigDecimal` throughout with a consistent `HALF_UP` at scale 2,
and the split is computed as "one side rounded, the other takes the remainder",
so it cannot drift.

---

### How to fix these — the work order that was carried out

**This was executed on 2026-09-03 and the result is §6z.** It is kept because it
is the reasoning behind the three fixes and it names traps that will apply again
to the next migration. Where §6z and this section disagree, §6z is what actually
happened — notably: the N+1 turned out to walk seven associations per row rather
than four, and `phase_aq`'s `EXPLAIN` proof had to be built at a realistic row
count, because on `coach_ratings`' actual four rows Postgres correctly prefers a
sequential scan whether the index exists or not.

**Do them in the order A, C, B.** A is deployment-blocking and small; C is one
line and makes B's benefit visible; B is the largest diff and the least urgent.
They do not conflict — A touches properties and one config class, C touches one
property, B is a migration.

Next migration letter is **`phase_aq`** (`phase_ap` was §6u's promo limits).

---

#### A. Pin the timezone

**The fact that decides the fix:** this machine runs `Africa/Cairo` (EEST,
+0300) and the local Postgres has `TimeZone = Africa/Cairo`. **Every row already
in `deeebb` is Cairo local time.** So pinning to `Africa/Cairo` preserves what
the existing data means; anything else silently reinterprets it, and there is no
column to tell you it happened.

Recommended, in order of how much they buy:

1. **Pin the JVM zone** — `TZ=Africa/Cairo` in the deployment environment, and
   `spring.jackson.time-zone=Africa/Cairo` so serialized timestamps agree.
   Belongs in `application-prod.properties` and in whatever runs the container.
2. **Make `ProductionSafetyCheck` refuse to boot without it.** That class already
   refuses on five settings and is the established place for "this deployment is
   not safe" (§6h). Check `ZoneId.systemDefault()` against an expected value
   from configuration rather than hard-coding Cairo — a second city is the
   scenario this is protecting against.
3. **Add a test.** `ProductionSafetyCheckTest` already exists and covers the
   other five; follow its shape.

**What this does not fix**, and say so rather than implying otherwise: DST still
means one local hour a year does not exist and one happens twice, and a slot in
that hour is still ambiguous. Pinning makes the system *specified*, not
*timezone-correct*. The real answer is `timestamptz` and `Instant` for anything
compared against `now()`, which is a schema migration across 105 columns and is
only worth it if this ever serves a second city — decide deliberately, do not
drift into it.

**Verify:** boot under the `prod` profile with `TZ` unset and confirm it refuses;
set it and confirm it starts. `ProductionSafetyCheckTest` is the pattern.

---

#### C. Stop the N+1 — one line first

```properties
spring.jpa.properties.hibernate.default_batch_fetch_size=50
```

in `application.properties`. That turns "one query per row per association" into
"one query per 50 rows per association" — for a 200-row booking list, roughly
800 queries becomes roughly 16. No code change, no risk to correctness.

Then, only if a specific endpoint is still slow, add `@EntityGraph` or
`JOIN FETCH` to that query. Do not start there: the blanket setting fixes every
list at once and the targeted version is per-query work forever.

**Verify:** set `spring.jpa.show-sql=true` locally, `GET /api/bookings/client/{id}`
against a client with a few dozen bookings, and count the SQL lines before and
after. That count is the whole point, so put it in the commit message.

---

#### B. Index the foreign keys

Generate the list rather than typing it — it is 82 rows and will be wrong by
hand:

```sql
SELECT 'CREATE INDEX idx_' || c.conrelid::regclass || '_' || a.attname ||
       ' ON ' || c.conrelid::regclass || ' (' || a.attname || ');'
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
WHERE c.contype = 'f' AND array_length(c.conkey, 1) = 1
AND NOT EXISTS (SELECT 1 FROM pg_index i
                WHERE i.indrelid = c.conrelid AND i.indkey[0] = c.conkey[1])
ORDER BY 1;
```

Run it against `fitlink_it` (clean schema, no dev drift), paste the output into
`phase_aq_foreign_key_indexes.sql`, then follow §2's normal routine: apply to
`deeebb` and `fitlink_it`, hand-patch the baseline, and re-verify by restoring
the baseline into an empty database and diffing it against the phase-built one.

**Three things to know before you start:**

- **Hand-patch the baseline, do not regenerate it.** A fresh `pg_dump` rewrites
  ~500 unrelated lines of CHECK-constraint spelling and buries the change. §6u
  learned this; the four pre-existing cosmetic differences noted in §0.1 are the
  residue.
- **The CI table-count assertion is safe** — indexes do not change the count of
  80 tables.
- **Check the generated names against what exists.** Some tables already have an
  index on that column under a different name; the query above excludes those,
  but a name collision with an existing index on a *different* column would fail
  the migration. `\di` in `fitlink_it` if anything errors.

**Verify:** re-run the counting query and expect 0, then re-run the `EXPLAIN` in
§0.2b B and expect an Index Scan rather than a Seq Scan. Both belong in the
commit message — a performance change with no before-and-after in it is a claim,
not a result.

---

**One habit worth carrying over from §6u–§6y:** each of these gets a test that
was *made to fail first*. For A that is booting without the setting; for C it is
the query count; for B it is the `EXPLAIN`. §6w records what happens when a
revert check silently does not revert — it manufactures confidence, which is
worse than having no check at all.

---

## 0.2c A third sweep, 2026-09-03 — **all three fixed the same day (§6aa)**

§0.2a read the packages the brief never opened. §0.2b asked what the code never
says. This one asked a third question: **what exists on one side of the wire and
not the other?** — because two repos that are only checked against each other for
*role* can drift in every other direction silently.

Same honesty rule. Each finding names the command that found it. **All three
were fixed on 2026-09-03 — the work is §6aa**, including the session screen that
first landing left open. The
diagnosis below is kept in the tense it was written in. The clean results are
recorded too, because the expensive part of a sweep is re-deriving what somebody
already checked.

### What was checked and found clean

Recorded so nobody spends an afternoon on it again.

- **Every call the frontend makes hits a real endpoint.** All 292 distinct
  `(method, path)` pairs in `frontend-call-surface.json` resolve against the 320
  endpoints parsed out of the controllers. Zero dead calls. `FrontendCallSurfaceTest`
  checks *role*, not *existence*, and the frontend has no tests, so nothing in CI
  was asking this question — it happens to be clean anyway.
- **No endpoint takes an owner id nobody checks.** All 38 path variables used by
  controllers are either handled by `OwnershipGuard` (35 names), routed under
  `/api/admin/**` where the route rules close them (`appealId`, `issueId`,
  `promoCodeId`, `specialtyId`, and `publicId` on `QrAdminController`), or checked
  in the handler itself — `QrHolderController.image` compares
  `credential.getSubject().getId()` against the `{userId}` in the path. And
  `longTailAllowed` ends every branch in `false`, so a *known* name on an
  unlisted route is refused rather than inheriting somebody else's rule.
- **The §0.2a 1 defect has no siblings.** Every purchase path takes its price
  from the server: `promoRedemptionService.redeem(..., serverPrice)` in
  `BookingServiceImpl`, and package / membership / class already did. The
  request-body money fields that remain are admin setters (revenue share,
  appeal reversal) and owner-set catalogue prices, which is what they should be.
- **`X-Request-Id` is sanitised** — length-capped and character-allowlisted in
  `CorrelationIdFilter`, so §6l's log-injection call-out is closed, not just noted.

### 1. Two complete backend features have no user interface

```bash
grep -rni "strava\|/api/fitness" ../fitlink--frontend/src   # nothing
grep -rn  "auth/sessions\|logout-all"  ../fitlink--frontend/src   # nothing
```

**The Strava integration.** `oauth_accounts` and `fitness_connections`,
`AbstractOAuth2FitnessProvider`, `StravaProvider`, the OAuth state machine with
its own replay protection, and four endpoints — `POST /api/fitness/{provider}/connect`,
`GET /api/fitness/{provider}/callback`, `GET /api/fitness/connections`,
`DELETE /api/fitness/{provider}`. The frontend does not mention Strava anywhere.
A whole batch of integration work that no user can reach.

**Session management.** `GET /api/auth/sessions` lists a user's live sessions and
`POST /api/auth/logout-all` kills them. Neither is called from anywhere. This one
is security-shaped as well as a feature gap: a user who thinks their account is
compromised has no way to see their sessions or end them, and finding 2 below is
why that matters more than it looks.

Whether either was deliberately deferred is not something the code can say — it
is a question for the project owner, and it is the main input to "what is next".

### 2. A session that is used never expires, and `auth_sessions` is never swept

`AuthSessionService.authenticate` slides the expiry forward on every request:

```java
session.setExpiresAt(now.plusDays(sessionTtlDays));   // AuthSessionService:115
```

30 days, sliding, with **no absolute lifetime** — a token used once a month
stays valid indefinitely — and **nothing ever deletes a row**, so the table
grows for the life of the deployment. Revocation works and suspension cascades
correctly; this is about what happens when nobody revokes.

Sliding sessions are a normal choice and this is not a defect on its own. It
becomes one in combination: no absolute cap, no user-facing session list
(finding 1), and no sweeper. Any one of the three fixes most of it.

§0.2.6 named two tables that grow unbounded. This is the third, and the only one
where the rows are credentials.

### 3. A cleanup query exists and nothing calls it

```bash
grep -rn "deleteExpiredBefore" src/main src/test   # only its own declaration
```

`OAuthStateRepository.deleteExpiredBefore` is written, correct, and dead —
`oauth_states` accumulates one row per OAuth attempt forever because nobody
wired a `@Scheduled` to the sweeper that was already built for it. The
cheapest finding in any of the three sweeps: a scheduler class of about ten
lines, following `StaleCashPurchaseSweeper`, and `SchedulerLock` from §6w is
already there to keep it to one instance.

### What this means for the 360 tour

**The tour is not the next step, and not because something outranks it — because
it is blocked.** [FILE_SECURITY.md](FILE_SECURITY.md) §5 states it is not
functional and not tested, and its one hard rule — user-supplied tour assets must
never be served as same-origin trusted content — cannot be implemented before
there is somewhere to serve them *from*. §0.2 item 3 is that gap: no file
storage exists, `StorageProvider` is a seam, and certificates are still URL
strings. Building the tour before R2 means building the version whose security
rule cannot be honoured.

So the order that falls out of this sweep is: **3** (ten lines, closes a hole
somebody already wrote the fix for), then **1** — which is a product question
rather than an engineering one, and the only one of these that adds anything a
user can see — then **2**, then file storage, and the tour after it.

---

## 0.2d A fourth sweep, 2026-09-03 — nothing is blocking file storage

Run to answer one question before starting the next big thing: **is there
anything open that should be done first?** Answer: **no.** Six findings, none of
them a live defect, none of them a reason to delay §0.2 item 3.

This sweep asked what the previous three did not: *what did the code stop using
without deleting?* §0.2c 3 came out of exactly that shape — a repository method
that was written, correct, and called by nobody — so the check was generalised
and run over everything.

### 1. Eleven repository methods nobody calls

Of 242 declared across all repositories. **None is a live hole** — checked one
by one, and each has a live equivalent or was superseded:

| Method | What replaced it |
|---|---|
| `averageStarsForCoach`, `averageStarsForGym` | `RatingAggregateService` uses `countForCoach` + `sumStarsForCoach` and divides in `BigDecimal` — exact, where `AVG()` is a double |
| `findByProviderAndEventId` | webhook dedup catches `DataIntegrityViolationException` on `uq_provider_events_provider_event` instead. The race-free version won; this is the check-then-act leftover |
| `findByGoogleId` | `oauth_accounts` — `OAuthAccount`'s own javadoc says it replaces `User.googleId` |
| `findActiveBy{Booking,ClassRegistration,ClientPackage}Id` | QR credentials are reached by public id |
| `findByTokenExpiresAtBeforeAndNeedsReauthFalse` | nothing. See below |
| `countByUserId`, `existsByCoachIdAndClientIdAndSessionType`, `findByPromoCodeId` | unused, no equivalent needed |

**The one worth a second look** is `findByTokenExpiresAtBeforeAndNeedsReauthFalse`.
Its javadoc describes a proactive token-refresh sweep — find connections whose
token expires soon and are not already known-dead — and **that job does not
exist**. Exactly the shape of §0.2c 3. The stakes are far lower:
`freshAccessToken` refreshes lazily on use and marks `needsReauth` on failure,
so nothing is broken; the sweep would only move the refresh off the user's
request. Worth either writing or deleting, and deleting is defensible.

### 2. Six settings exist only as inline Java defaults

Read by `@Value` with a default, declared in no properties file, so an operator
reading `application*.properties` cannot see they exist:

```
fitlink.auth.session-ttl-days           :30         AuthSessionService
fitlink.auth.session-absolute-ttl-days  :90         AuthSessionService  (added in §6aa)
fitlink.payments.currency               :EGP        PaymentWebhookService
fitlink.qr.ttl-seconds.settlement       :900        QrCredentialService
fitlink.qr.ttl-seconds.entry            :60         QrCredentialService
fitlink.security.max-request-bytes      :10485760   RequestSizeLimitFilter
```

Nothing is broken — every one has a working default. But two QR lifetimes and a
request-size cap are security parameters, and a security parameter nobody can
find is a security parameter nobody reviews. They belong in
`application.properties` with their reasons, the way `fitlink.time-zone` now is.

### 3. Seven config keys read by nothing

All in `application-local.properties`. `fitlink.email.api-key` and
`from-address` are ahead of code, which is fine — §0.2 item 4. But
**`fitlink.fitness.fitbit.*` and `fitlink.fitness.garmin.*` are leftovers**:
`phase_al` narrowed the provider CHECK to `'STRAVA'` only and deleted those
rows. The keys are an invitation to fill them in and expect Fitbit to work.
Delete them.

### 4. Two more tables grow unbounded than §0.2.6 named

§0.2.6 named `idempotency_keys` and `provider_events`. Both are still unswept —
and so are **`notifications` and `qr_scan_events`**, which were never on the
list. `auth_sessions` and `oauth_states` are now swept (§6aa), so the pattern
and the two examples to copy both exist; `AuthSessionSweeper` is nineteen lines.

Ranking them honestly: `notifications` grows fastest and matters least;
`qr_scan_events` is an audit trail and should probably be *kept*, which is a
decision rather than an oversight and should be written down either way.

### 5. `User.googleId` is written and never read

Kept in sync during the `oauth_accounts` migration and never removed. A column
that is maintained and consulted by nothing is a future bug — somebody will read
it, believing it authoritative, after it has drifted.

### 6. The frontend swallows 91 errors

`.catch(() => {})` and friends, across 91 sites. Most are background loads that
should not break a page, and that is the right call. Some are not: clearing one
notification in `NotificationBell` swallows its failure, so the row stays and
the user is told nothing. Not a defect list — a pattern worth a pass, and one
that needs judgement per site rather than a sweep.

### What was checked and found clean

- **Zero `TODO`, `FIXME`, `XXX` or `HACK` in `src/main/java`.**
- **No empty catch blocks** anywhere in main.
- **No `console.log`** left in the frontend.
- **Webhook dedup is race-free** — the DB unique constraint, not a pre-check.
- **Rating averages are exact** — integer sum and count in `BigDecimal`, not
  a floating-point `AVG()`.

### The answer to "what next"

**Nothing here blocks file storage, and nothing here outranks it.** Everything
above is cleanup measured in minutes, and the two items with any weight —
the settings that should be visible (2) and the unbounded tables (4) — are
independent of it. §0.2 item 3 is the right next thing, and the 360 tour is
behind it.

---

## 0.3 Verification debt you are inheriting

**The role half is now checked every build (§6s), and the ownership half is
not.** `FrontendCallSurfaceTest` derives all 392 `(role, method, path)` calls
the 85 routed screens can make — from the frontend's own router, imports and
`src/api/` — and resolves each through the real `RolePolicy`. That is what
closed the 89-screen debt this section was written about, and it found five
more wrong entries on top of §6p's two.

> Note *why* the older tests missed all seven. `RolePolicyCoverageTest` asserts
> every endpoint **has** a rule. Every one of them had one. It was the wrong
> one, and no test on this side of the wire can know that — the caller settles
> it, and the caller lives in the other repo. §6s brings the caller here.

**What is still unverified is ownership.** A call the role rules permit can
still be refused by `OwnershipGuard`, which needs a database and a
relationship. Nine such calls were found and fixed (§6t) — by reading each one,
which is exactly the method this section exists to complain about. Nothing
drives that layer from the frontend's side, and building the equivalent is the
first item in §0.2.

> **Before the first deployment, still run with
> `fitlink.security.role-guard=report`.** It logs every refusal without
> applying it, so real traffic reveals a wrong entry without breaking anyone.
> Then switch to `enforce`. `ProductionSafetyCheck` refuses to boot in `report`
> mode, so this is a staging exercise, not a production one. It is now a second
> opinion rather than the only one — and worth keeping precisely because it
> sees what §6s cannot: real requests, with ownership applied, on paths built
> outside `src/api/`.

---

## 0.4 Traps that will cost you an afternoon

The first four are about this codebase; the last three are about Spring, and
each one was hit for real while building §6m–§6r.

- **A deploy failing with "Refusing to start" is `ProductionSafetyCheck`
  working.** Read the list it prints; fix the configuration rather than
  deleting the check (§6h).
- **A new endpoint that 403s for everyone is `RoleGuard` failing closed.** Add
  a rule to `RolePolicy`; do not add a bypass (§6g). Note that a single-`*`
  pattern does **not** cover a deeper path — that is exactly how the two 403s
  in §6p happened.
- **A new endpoint that 404s for everyone is `OwnershipGuard`, and the two
  guards fail differently.** 403 means the role rule; 404 means ownership. Any
  path carrying a `coachProfileId` is the coach's unless it is a public read or
  on `AFFILIATED_GYM_COACH_ROUTES` — including paths that do not start
  `/api/coaches`, like `/api/gyms/{gymId}/coaches/{coachProfileId}/packages` and
  `/api/bookings/coach/{coachProfileId}`. Seven endpoints were dead on that
  (§6t). Checking a fix needs both layers: widening one alone just changes the
  status code.
- **The release guard is `claimForRelease`, not the `settlementStatus` check
  above it.** Deciding on that check is exactly the bug that was fixed (§6i).
- **Two rules are held by row locks, not constraints, and nothing catches a
  miss.** A seat on a slot needs
  `AvailabilitySlotRepository.findByIdForUpdate` *before* it counts (§6m); a
  purchase's "you already have one of these" needs
  `ClientProfileRepository.findByIdForUpdate` (§6n). A new path that skips
  either can double-book or double-buy.
- **A `@Transactional` method a class calls on itself does nothing.** Spring
  applies it by proxy, and self-invocation never crosses the proxy. It is why
  `IdempotencyStore`, `WebhookEventStore` and `QrSettlementService` are separate
  beans rather than tidier methods.
- **A constraint violation cannot be caught inside its own transaction.** It has
  already been marked rollback-only, so returning normally fails the commit with
  `UnexpectedRollbackException` — an error nowhere near its cause. The claim
  throws and the caller catches, outside (§6q, §6r).
- **`@ConditionalOnMissingBean` only works in an `@AutoConfiguration`.** On a
  scanned `@Component` it is evaluated against a half-built registry and the
  bean silently does not exist — the context started with *no* `PaymentProvider`
  at all. `ProviderDefaults` is registered through
  `META-INF/spring/…AutoConfiguration.imports` for this reason (§6r).
- **`StoredUrlPolicy` matches literal hosts and does not resolve them.**
  Whoever adds the first server-side fetch of a stored URL must
  resolve-and-check at the point of fetch (§6k).
- **Media validation runs in `@PrePersist`/`@PreUpdate`** on five entities. A
  *new* media column has to be added to its entity's hook by hand (§6k).

---

## 1. The setup

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend` — Spring Boot 3.4.1, Java 21, Maven |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend` — React 18 + TS + Vite, Tailwind |
| **DB** | Postgres on **port 5434**, db `deeebb`, user `postgres`. The integration suite uses a second, throwaway db `fitlink_it` on the same server — §0.1 provisions it |
| **Schema** | `ddl-auto=validate` — **hand-run SQL only**, no Flyway/Liquibase. Files in `src/main/resources/db/`. A **fresh** database gets `baseline_2026_09_25.sql` alone (§2); the `phase_*.sql` increments are history, not a runbook. Column reference: [SCHEMA.md](SCHEMA.md) |
| **Secrets** | `src/main/resources/application-local.properties`, gitignored. The import is `optional:` since 2026-08-30 — it had to be, see §6h — but `ConfigPresenceCheck` still fails startup outside production if a required key is missing, so the effect locally is unchanged. Env vars override it. |
| **Product** | Fitness marketplace (clients / coaches / gyms / admin), Alexandria-only, EGP |

**Build** — the default JDK on PATH is 24 and Lombok dies on it:
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -q compile
```
A `TypeTag :: UNKNOWN` error means wrong JDK, not broken code.

**Run a second instance to verify, rather than disturbing the user's:**
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```
A clean boot also proves every entity matches the applied schema. Drop `-o`
(offline) if you have added a dependency.

**Frontend**: `npx tsc --noEmit`. Dev server via the `frontend-verify` launch
config (port 5175, points at backend 8081).

---

## 2. Commit history and the schema

**Current state — branches, heads, test counts, databases — is §0.1.** This
section is the older history and the schema convention, both of which age more
slowly.

The commits behind §6a–§6l, each verified green before it was made:

| Repo | Commit | Contents |
|---|---|---|
| backend | `861ff8f` | 38 files — session-derived identity, coach-only nutrition, the wearable removal, and the fixes listed in §6a |
| frontend | `9edcc26` | 14 files — merged My Progress sections, `/client/workouts` deleted, coach deep-links, `RouteFallback` |
| backend | `40bb770` | the booking actions pinned to the session — §6b |
| backend | `b1a500a` | password reset stops vending tokens — §6d |
| backend | `410e5fe` | the query-parameter / body owner-id sweep — §6e |
| backend | `c98db36` | held payments refund out of escrow — §6c (merged as `9bd1e63`) |
| frontend | `1e911fe` | `completedBy` dropped from `bookingsApi.complete()` |
| backend | `0c54ac3` | the schema baseline a fresh database needs — see below |
| backend | `98259ba` | the waitlist offer actions pinned to the session — §6f |
| backend | `84e901f` | role authorisation, and the two authorisation documents — §6g |
| backend | `890771e` | the production profile, the boot gate and `SECURITY_ARCHITECTURE.md` — §6h |
| backend | `a36b325` | the money-path tests, and the two concurrency fixes they found — §6i |
| backend | `7d857a6` | the QR credential tests; no defects found — §6j |
| backend | `e432f94` | document and URL validation, and the SSRF audit — §6k |
| backend | `36f14cf` | correlation ids, the audit trail and Sentry — §6l |

Everything from §6m onward is in the single commit named in §0.1 — six pieces
of work that share too many files to split without partial staging that could
not be verified. The commit message enumerates them and points here.

`backend` was pushed to `origin/backend` on 2026-08-30, everything through
`0c54ac3`. **Both branches are now ahead of their remotes and neither has been
pushed** (§0.1). "Nothing is deployed anywhere" refers to running environments,
not to the remote.

**Provisioning a fresh environment is now one file, not a chain.**
`baseline_2026_08_30.sql` is a complete schema snapshot of the local DB — 78
tables, structure only, taken at phase_al. A new environment runs that and
nothing else. See "Provisioning a fresh database" below for why the phase files
cannot do this job.

Still true: no environment other than the local databases exists, so nothing is
deployed anywhere. Anything under §5 (the destroyed dev password hashes, the
duplicated rate limiters, in-memory rate limiting) is also still live — being
committed did not make it fixed.

**The baseline has been amended by hand three times since it was cut** (§6o,
§6q, §6r) rather than re-dumped: the local Postgres is now 18, and its
`pg_dump` rewrites every CHECK constraint into a different-but-equivalent form,
so a re-cut would bury the real changes under several hundred cosmetic ones.
Each amendment was verified by restoring the whole file into an empty database
and diffing it against one built from the phase files.

**The two stale worktrees are gone** (2026-08-30). Both
`.claude/worktrees/` entries were removed and their `claude/*` branches
deleted; `git branch -d` accepted both without `--force`, which is git
confirming neither held a commit missing from `backend`. Only the main
checkout and `main` remain. `funny-noether-82e3b7` carried two uncommitted
files, both superseded — an earlier draft of the `JOIN FETCH` already in
`ClassRegistrationRepository`, and a `launch.json` entry pointing into its own
directory.

Still check `git status` in both before assuming the tree is clean; this line
ages fast.

### Provisioning a fresh database

**Run `db/baseline_2026_09_25.sql` and stop.** Do not follow it with the
`phase_*` files.

```bash
createdb -h <host> -p <port> -U <user> <dbname>
psql -h <host> -p <port> -U <user> -d <dbname> -v ON_ERROR_STOP=1 \
     -f src/main/resources/db/baseline_2026_09_25.sql
```

An earlier version of this section said a fresh environment needed
`phase_ah` … `phase_al` in order. That was wrong and would fail on the first
statement. Those files are increments, and **nothing in `db/` ever creates
`users`, `bookings`, `payments`, `disputes`, `availability_slots`,
`client_packages` or `client_memberships`** — `phase_ah` is pure
`ALTER TABLE disputes`. There is no `phase_a` … `phase_f`, and
`ddl-auto=validate` means Hibernate will not fill the gap. The running local
database was the only complete copy of the schema, which is what the baseline
captures.

Replaying the chain on top of the baseline does not work either: the phase
files are not idempotent — 9 unguarded `ADD COLUMN` (`phase_g,h,i,j,k,l,m,n`),
3 bare `CREATE TABLE`, 8 bare `CREATE INDEX`, 39 `ADD CONSTRAINT` (which
Postgres cannot guard at all). The first duplicate column aborts the
transaction.

Verified 2026-08-30: restores clean into an empty DB, matches `deeebb` exactly
on tables/columns/indexes/constraints (78/682/187/829), and the app boots
against it with no schema-validation error.

New schema changes still go in a **new** `phase_*` file, applied in order to
databases that already exist. Re-cut the baseline when that tail gets long.
If you ever do replay history by hand, note that alphabetical sort puts
`phase_aa` *before* `phase_g` — the real order is single-letter `g`→`z`, then
double-letter `aa`→`al`.

The phase files are kept as history — they record *why* each change was made,
which the mechanical dump cannot. Read them, do not run them. Everything
through `phase_al` is in the baseline; the most recent five were:

| File | What it adds |
|---|---|
| `phase_ah_dispute_partial_refund.sql` | `disputes.paid_amount / refund_percentage / refund_amount` |
| `phase_ai_qr_credentials.sql` | `platform_account`, `qr_credentials`, `qr_scan_events`; settlement columns on `payments` and `client_memberships` |
| `phase_aj_auth_sessions.sql` | `auth_sessions` |
| `phase_ak_email_normalization.sql` | canonicalises stored emails; replaces `uq_users_email` with a unique index on `lower(email)`. Aborts rather than guessing if two accounts already differ only by case. |
| `phase_al_drop_wearable_providers.sql` | narrows the provider CHECK on `oauth_states` and `fitness_connections` to `'STRAVA'` only, and deletes any Garmin/Fitbit rows. |
| `phase_an_idempotency_keys.sql` | the `idempotency_keys` table — §6q. Applied to `deeebb` 2026-09-02. |
| `phase_ao_provider_events.sql` | the `provider_events` table — §6r. Applied to `deeebb` 2026-09-02. |
| `phase_am_package_delivery_mode.sql` | replaces `coach_packages.is_online` with `delivery_mode` (`IN_PERSON`/`ONLINE`/`BOTH`) — §6o. **Applied to `deeebb` 2026-09-02**; 3 rows carried across (2 ONLINE, 1 IN_PERSON) and the app boots clean against it. |

**The baseline now carries phase_am too, amended by hand rather than
re-dumped.** The local Postgres is 18 and its `pg_dump` rewrites every CHECK
constraint into a different-but-equivalent form, so a re-cut would bury one real
change under several hundred cosmetic ones. The file says so at the top of its
dump header. Verified: the amended `coach_packages` block matches what
`phase_am` produces on a database built from the old baseline.

The schema is not the whole story: `phase_ai`'s work also needs a secret that
lives outside it — `fitlink.qr.signing-key`
(`openssl rand -base64 32`). One was generated locally; other environments need
their own. **Rotating it invalidates every outstanding QR at once** — that is
the intended emergency lever.

---

## 3. The three features built most recently

Read [SECURITY-QR.md](SECURITY-QR.md) for the full threat model. Summary:

### a. Credit is the payout rail

Every completed payment lands in the earner's `credit_balance` at the moment the
money is real. `EarningsCreditService` is the only writer.
`PaymentServiceImpl.record*` calls it right after saving the `payments` row and
`refund*` reverses it, so "paid" and "credited" cannot drift.

Direction differs by stream and this trips people up:
- **Sessions and packages are coach-led** — an independent coach takes 100%; an
  affiliated one takes their share and `coach.affiliatedGym` takes the cut.
- **Classes are gym-led** — the coach takes their agreed share and
  `classSchedule.gym` (the schedule's gym, *not* the coach's affiliation) keeps
  the rest.
- **Memberships** write no `payments` row at all; the gym keeps the whole fee.

`CoachProfile.gymRevenueSharePercentage` stores the **gym's** cut. The gym-facing
UI edits the *coach's* share and `setSessionShare` inverts it.

### b. QR settlement gates everything

A scan is what makes money real. `QrSettlementMode` names the effect, not the
payment method:
- `RELEASE_HELD` — VISA **and CREDIT** behave identically: charged at booking,
  the whole amount parked in `platform_account` (admin's My Credit), released to
  coach/gym on scan.
- `CONFIRM_CASH` — nothing recorded until the scan; the scan *is* the
  confirmation, then the payment is recorded and credited straight to the earner
  (no escrow — the notes are already in their hand).

**Loyalty points are scan-gated for everything.** No points on purchase,
completion or cash-confirm any more. Package sessions award 5; each scanned
membership entry awards 10.

**Membership passes rotate.** Not one reusable pass — the client's app mints a
fresh 60-second credential each time and revokes the previous. A partial unique
index keeps one ACTIVE credential per membership.

The security model, stated the way it must keep being stated: **a QR can be
photographed and nothing prevents that.** What is prevented is *reusing* the
credential — single-use, short-lived, signed, bound to a holder and an authorised
scanner, settled server-side.

### c. Authentication

Opaque 256-bit bearer tokens, stored only as SHA-256 in `auth_sessions`.
Server-side sessions **not JWTs**, deliberately: this app suspends accounts, and
a token that cannot be revoked makes suspension theatre.

- Deny by default (`anyRequest().authenticated()`); `PUBLIC_ENDPOINTS` is the
  short explicit allowlist.
- `/api/admin/**` **and** `/api/auth/admin/**` require ADMIN. The second matters
  — admin creation lives under `/api/auth`, so the first pattern misses it.
- `PATCH /api/disputes/*/resolve` and `GET /api/disputes/open` are ADMIN by route
  rule. Ownership is the *wrong question* there: the person who raised a dispute
  is a party to it, so a party check would let them refund themselves.
- **`OwnershipGuard`** (interceptor on `/api/**`) pins every owner id and record
  id in a path to the session. Refuses with **404, not 403**, so ids cannot be
  probed.
- **`RoleGuard` + `RolePolicy`** (2026-08-30, `84e901f`) run *before* it and
  answer the other question: may an account of this *kind* call this endpoint at
  all. One ordered table covers all 319 endpoints. Refuses with **403** — the
  opposite choice to OwnershipGuard, and deliberately so: a role refusal is
  identical for every id, so it confirms nothing.
  **It fails closed.** An endpoint no rule matches is refused, so a new endpoint
  written without an authorisation decision 403s in development rather than
  shipping open. `RolePolicyCoverageTest` enumerates the real controller surface
  by reflection and fails the build if any endpoint loses its rule — if you add
  an endpoint and it 403s for everyone, that is this, and the fix is a rule in
  `RolePolicy`, not a bypass.
  `fitlink.security.role-guard=report` logs refusals without applying them, for
  proving the table against real traffic. It warns at boot; **it is a bypass and
  must not be what production runs.**
- CSRF stays disabled and that is correct: header auth + `STATELESS`, no cookie
  to ride. **Revisit in the same commit if auth ever moves to cookies.**
- Frontend: token in `localStorage` (`fitlink_session_token`), attached by
  `api/client.ts`; any 401 clears the session app-wide. Boot calls
  `/api/auth/me`, not a cached id. Google sign-in needs the extra
  `/api/auth/google/session` call to get a token.

---

## 4. Gotchas that will cost you time

- **There is no devtools — restart the backend after every change.** A 404 on an
  endpoint you just wrote almost always means the running app has not reloaded.
  (Unmapped URLs used to return *500*; `GlobalExceptionHandler` now handles
  `NoResourceFoundException` and returns 404, so a 500 no longer means "route
  missing".)
- **`Booking`'s slot field is `availabilitySlot`**, not `slot`.
- **A shell's working directory persists between tool calls.** A `cd` into a
  subdirectory stays in effect for every later command, so a heredoc writing a
  relative path lands somewhere unintended. Three integration tests were written
  to `it/support/src/test/java/...` this way and nothing complained: Maven globs
  `src/test/java/**/*.java` and javac tolerates a package/directory mismatch when
  files are passed by path, so the suite was green the whole time. It surfaced
  only in a commit's file listing. Use absolute paths, or check `pwd`.
- **Hibernate 6**: derived Spring Data methods that traverse a `@ManyToOne` fail.
  Use explicit `@Query` JPQL. Direct field comparisons work fine.
- **`@Transactional` on a self-invoked method is a no-op.** Spring applies it by
  proxy, so a method calling its own annotated method runs with no transaction at
  all. This silently broke QR consume+settle atomicity; it is now split across
  two beans. Watch for it.
- **Entities loaded in one transaction are detached in the next.** A
  `@Transactional(readOnly = true)` verify step hands the next step an entity
  whose lazy associations are dead proxies. Re-load by id inside the transaction
  that mutates — this also closes the TOCTOU window.
- **LEFT JOIN is load-bearing in the ownership queries.** An unassigned coach, an
  independent coach with no gym, or a class with no named coach makes an inner
  join drop the row and return 0 **even for the record's own client**.
- **Path variables have aliases.** A class registration is
  `classRegistrationId`, `registrationId` *and* `classRegId` in different
  controllers; a membership is `clientMembershipId` and `membershipId`. Any
  cross-cutting guard must match every spelling or it protects a third of the
  endpoints while looking finished.
- **`bookings.availability_slot_id` is uniquely indexed only *partially*** —
  `WHERE status <> 'CANCELLED'`. Cancelling frees the slot.
- **`coach_ratings` has two sources** — a `booking_id` or a
  `class_registration_id`. **Always null-check `getBooking()`.**
- **Postgres `char(n)` is `bpchar`** and fails Hibernate's `varchar` validation.
  Use `varchar(n)`.
- **Admin screens are English-only** and format money with a local `formatEGP`.
  Client/coach/gym screens use `useFormat()` and i18n keys.

---

## 5. Known debt I introduced — please fix or hand to me

1. **Duplicated rate limiters.** `common/util/RateLimiter` already existed, with
   a *better* atomic `compute()` implementation, and is used by
   `FitnessConnectionController`. I did not look first and wrote two more:
   `qr/service/QrRateLimiter` and `auth/service/LoginRateLimiter`. They should
   delegate to the shared one. `LoginRateLimiter`'s reset-on-success is the only
   genuinely new behaviour and would need a small addition to the shared class.
2. **Five dev password hashes destroyed.** My backup-then-overwrite ran in the
   wrong order and the backup captured already-overwritten values. Users
   **16, 17, 18, 28, 31** now have the password `TestPass!234`; their originals
   are unrecoverable. User 27 was restored correctly. Local dev data only.

   **This is why signing in "with the correct credentials" fails.** Those five
   include `abdelrahmaneldeeb10@gmail.com` (31) and the admin
   `abdelrahmaneldeeb19@gmail.com` (16), so the everyday accounts are exactly
   the ones whose password silently changed. All five carry the identical hash
   `$2a$10$Yl48k664/…OLkzC` — same salt and digest, which is the fingerprint of
   one batch write. Confirmed against `BCrypt.checkpw` and by logging in over
   the real API. If someone reports this again, the answer is the password, not
   the login code.

   Separately — and now **fixed**, 2026-08-29 — email was never normalised.
   `findByEmail` was exact-match while nothing trimmed or lower-cased on the way
   in, so a capitalised first letter (which a phone keyboard supplies by itself)
   produced that same "Incorrect email or password" with a correct password.
   Both lookups now match on `LOWER(TRIM(...))` and `phase_ak` makes the
   database agree. **If someone reports a failed login now, it is the password
   above, not the lookup.**
3. **All rate limiting is in-memory and per-instance.** Two backend instances
   each allow the full quota; a restart forgets everything. Redis is the fix.

---

## 6. Genuinely open, by priority

| | Item | Why it matters |
|---|---|---|
| 1 | **Paymob and Google Calendar are simulated** | No real SDK call anywhere. Blocked on credentials and a merchant account, not on code. Since §6r the *seam* exists and the webhook is proven against a mock, so integrating one is a new class rather than a refactor — [PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md). |
| 2 | **TLS termination itself** | The application half is now **done and rehearsed** (§6h): `application-prod.properties` sets `require-https` and `forward-headers-strategy` together, and `ProductionSafetyCheck` refuses to boot with only one. Verified under the prod profile — plain HTTP gets 302, `X-Forwarded-Proto: https` gets 401. Holding a certificate and terminating TLS remains deployment's, and no setting here can do it. |
| 3 | **No refresh-token split; 30-day sessions** | Deliberately left. Sessions are DB rows, `authenticate()` re-reads status and role on *every* request, and revocation is wired into suspension, password change and sign-out-all — so a refresh split would buy little that live revocation does not already give. Revisit if sessions ever move to a stateless token. |
| 4 | **Integration coverage: the hole is smaller and named** | 340 unit tests, **0 frontend tests**, plus 32 integration tests against a real Postgres (§6m–§6t), all of it now running in CI (§0.1). The four database primitives that carried three phases of concurrency work are exercised for real rather than modelled, and the exercise found a fifth that did not exist at all (slot capacity, since fixed). The suite now also covers duplicate purchases, idempotency and the payment webhook over real HTTP. **Still unexercised:** `lockSingleton()` has no test of its own; the ownership layer is asked its questions directly (§6t) but never driven end to end through a request; and the frontend still has no tests, only a compile. **And see §0.2a 10 for the part this row understates:** all 38 test classes are auth, money, QR or concurrency, so 23 packages — `nutrition`, `rating`, `workout`, `gym`, `pkg`, `schedule` among them — have no test of any kind. See §0.3, the bigger version of this row. |
| 5 | **Notifications never leave the database** | `NotificationServiceImpl` writes a row and logs a line. `EmailProvider` and `SmsProvider` are the seams (§6r) and neither has an implementation, so still no push, email or SMS, so a client only learns a booking was cancelled if they open the app. Waitlist offers suffer most — they expire on a timer nobody is told about. Delivery is a swap inside one class; the translatable key/params shape is already right. **Not to be confused with the audit trail added in §6l** — that records what happened for operators, not for users. |
| 6 | **No file *storage* exists — but documents are already being uploaded** — `StorageProvider` is the seam (§6r) | This row used to read "no file upload exists". That was true of the architecture and **false of the data**, which is how it went unnoticed: a coach's certification arrives as a base64 `data:` URL and is written to an unbounded `TEXT` column, from a **public** endpoint. Bounded and type-checked since §6k, but the documents still live in the database rather than object storage, there is no malware scanning, and profile/gym/panorama images remain client-supplied URL strings. See [FILE_SECURITY.md](FILE_SECURITY.md). |


**Closed recently, kept here so nobody re-opens them:** password reset no longer returns the token (§6d, `b1a500a`) — though the *feature* is still unavailable until somebody implements `PasswordResetDelivery`, which is why item 5 below still matters — and the held-payment refund double-funding (§6c, `c98db36`).
### 6a. Closed since the last rewrite

> Everything under this heading is **committed** — backend `861ff8f`,
> frontend `9edcc26`. See §2.

#### The 2026-08-29 batch

**Product changes, all client- or coach-facing.**

- *My Progress* (`/client/health`) is now the one place a client looks at
  themselves. It had **two** workout collapsibles stacked ("Upcoming Workouts",
  "Completed Workouts"); they are one **Workouts** section with an
  Upcoming | Completed toggle, reusing the pill control from My Bookings. Its
  two health-note sections ("Add a Health Note" above "Health Notes") are
  likewise one — the add form sits inline above the list behind an Add/Cancel
  toggle.
- **`/client/workouts` is deleted**, page and route. It duplicated the merged
  section exactly — same endpoints, same seeding rule, same form. Its one extra
  touch (a hint saying the form was pre-filled from the coach's plan, which was
  *hardcoded English*) was ported into My Progress as a proper
  `client.workouts.logPrefilledHint` key. The Profile row that linked to it is
  gone too.
- **Clients can no longer author nutrition.** `saveOwnPlan`, `deleteOwnPlan`,
  `reuse` and their grocery twins are removed from controllers *and* services,
  so nothing can re-expose them by adding a mapping. What remains for a client
  is following a plan (`markCompleted`), ticking off shopping
  (`setItemPurchased`) and asking a coach (`/requests`). `DietPlanSource.CLIENT`
  is kept for historical rows; there were none, so nothing was orphaned.
- **A coach may write one diet plan and one grocery list per client per calendar
  day.** Counted separately, so both are possible on one day but not two of
  either. The cap counts **creations, not saves** — editing the plan already
  written stays free, because blocking that makes a typo uncorrectable until
  tomorrow. Bounded by `createdAt >= LocalDate.now().atStartOfDay()`, so it
  resets at local midnight rather than rolling 24 hours.
  Note this is *not* redundant with `uq_diet_plans_client_date`: that constraint
  allows one plan per **plan_date**, so a coach could otherwise write plans for
  the 30th and 31st both today.
- **Coach → My Clients** rows for *active* packages now carry "Diet plan" and
  "Grocery list" buttons that deep-link into the existing coach pages with the
  client preselected (`?clientProfileId=&clientName=`) and a blank draft open.
- **Wearables are gone.** `GARMIN` and `FITBIT` removed from the enum,
  `FitnessProviderKind` and `WearableFitnessProvider` deleted, `kind` dropped
  from the connection response, `phase_al` narrows the DB CHECKs. Strava is the
  only provider. The intended replacement — pushing FitLink workout plans *to* a
  band — was dropped after checking: Garmin can do it only behind
  developer-program approval, Fitbit's public API has no structured-workout
  push, and Whoop's is read-only.
- **A real 404 and a real error page.** `pages/RouteFallback.tsx` exports
  `NotFound` (wired as `path: '*'` inside all four role layouts plus a global
  one) and `RouteError` (wired as `errorElement` on every top-level branch).
  React Router's "Unexpected Application Error! 💿 Hey developer" panel is no
  longer reachable. The action is role-aware — client/coach/gym to their own
  home, admin to the dashboard, no session to sign-in.

**Security: caller-declared identity is gone from every endpoint that had it.**

`OwnershipGuard` reads **path variables only** — never a query parameter, never
a body — and an endpoint with *no* path variables is not checked at all. Any
endpoint taking its owner as `?userId=` or a body field was therefore
unguarded unless someone remembered. New `auth/service/SessionOwnership`
resolves the caller's own profile from the security context and refuses any
other, with **404 rather than 403** for the guard's own probe-resistance
reason. It offers `requireOwnClientProfile`, `requireOwnCoachProfile` and
`requireOwnParty` (role *and* id, for either side of a booking).

Wired into: class registration, both waitlist joins, the coach position
application, loyalty-perk redeem, and all three reschedule endpoints.

Two of these were live exploits, and both are regression-tested by name in
`SessionOwnershipTest`:

- `POST /api/classes/{id}/registrations` took `clientProfileId` from the body.
  Any signed-in client could register a stranger for a class and, on a card or
  credit method, **charge them**. Verified live: 404 for another client, 201 for
  your own.
- The reschedule endpoints took `approverProfileId` **and** `approverRole`, and
  checked only that the pair was consistent with the booking. Both halves came
  from the caller, so the requester could approve their own request wearing the
  other side's identity — a coach proposes, then approves as `CLIENT` with the
  client's real id, and reschedules (and charges) a client who never agreed.
  The role now comes from the session. The guard already gated `requestId`, so
  this was never open to an outsider — only to the other party, which is the
  population that matters.
- `POST /api/loyalty-perks/{perkId}/redeem?clientProfileId=` let any account
  **burn another client's points**. Verified live: attack 404s, victim's balance
  unmoved at 125, and the caller's own redemption still works.

**Also fixed.**

- `ClassAttendanceAutoCompletionScheduler` threw `LazyInitializationException`
  on **every run** since it was written — it read registrations outside a
  transaction, then touched `classSchedule.classDate` on a detached LAZY proxy.
  The query now `JOIN FETCH`es both associations, and `markAttended` is wrapped
  per registration so one bad row no longer aborts the run and strands every
  candidate behind it. Verified on a live boot: all five overdue registrations
  marked attended.
- **Login rejected correct credentials.** See §5.2 — `findByEmail` was
  exact-match. Fixed in code and in `phase_ak`.
- `setUserStatus(id, "SUSPENDED")` did not cascade while `suspendUser()` did, so
  the same admin action left sessions alive depending on the endpoint. Never
  exploitable (`authenticate()` re-checks status every request) but "suspended"
  meant two things in the database.
- `GlobalExceptionHandler` now returns **404** for `NoResourceFoundException`
  instead of 500-with-a-stack-trace-per-hit.
- `fitlink.security.require-https` added, default off locally; **on and paired
  with `server.forward-headers-strategy` under the `prod` profile** (§6h).

**Known cost.** Dropping the second fitness provider made
`OAuthStateServiceTest`'s cross-provider replay test unwritable — it needs two
providers to exist. The guard is still in `OAuthStateService` and still
correct; the assertion is preserved as a comment at the exact spot, to restore
in the same commit that adds a provider. That is why the count went 44 → 43.

---

#### Earlier in the same batch

**The ownership long tail is done.** `OwnershipGuard` now covers 23 further path
variables through a route-scoped dispatcher, backed by 24 new queries on
`AccessLinkRepository`.

Two things about it are worth knowing before editing it:

- **Rules match on the route, not the variable name.** They have to.
  `requestId` is a diet, grocery, workout *and* reschedule request; `slotId` is
  a coach's own calendar entry on one route and a queue anyone may join on
  another. A name-keyed rule locks legitimate callers out of half of them —
  which is exactly what an earlier draft of this did to the waitlist and
  reschedule endpoints before a live test caught it.
- **Every branch fails closed.** An id on a route not listed in
  `longTailAllowed` is refused. A new endpoint reusing one of these spellings
  gets a 404 until somebody adds it, which surfaces on first call, rather than
  inheriting a rule written for a different resource, which surfaces never.

Note the split between *seeing* a record and *acting* on it: endpoints like
`/api/invitations/{id}/respond` carry no owner id at all, so the guard is their
only authorisation and admits one party. Those queries are named `…By`;
visibility ones are `…VisibleTo`. Being registered for a class passes
`classScheduleVisibleTo` — you cancel your own place through it — but capacity
and the roster go through `classScheduleStaffedBy` instead.

**Class refunds now return what was actually paid** (§6 item 3 in the old list,
decided by the user). `ClassScheduleServiceImpl.deactivate` and
`SuspensionCascadeService.cancelAndRefundRegistrations` both credited the
client `classSchedule.priceEgp` and never reversed the gym's earning, so the
platform funded every gym-cancelled class out of nothing — and clients who paid
nothing (membership-covered, or unconfirmed cash) were credited full list price
anyway. Both now call `refundPortionOfClassPayment` and credit the figure it
returns, which is capped at what each party was actually paid.

Verified live: a class with two registrants, one who had paid 150 and one with
no payment row at all. The payer was credited 150, the non-payer nothing, and
the gym was debited exactly 150. Under the old code both would have received
150 and the gym would have kept its share.

### 6b. The booking actions now read the party from the session

Committed as `40bb770` (backend) and `1e911fe` (frontend).

`coach-cancel`, `complete` and both session-note endpoints carried the same
weakness the reschedule endpoints did: the service checked the passed
`coachProfileId` against the booking, but **both halves came from the caller**,
so the booking's *client* satisfied it by passing the coach id printed on the
booking they were already looking at. `OwnershipGuard` does not help — it pins
`bookingId`, which the client legitimately owns. The population this excludes
is the other party, which is the population that matters.

- **coach-cancel was worth more to the client than their own cancel path.** A
  coach cancellation refunds in full regardless of notice, where cancelling
  normally runs `chargeForLateBookingCancellation`; it also charges the coach a
  flat fee and records a strike, and `STRIKE_THRESHOLD` strikes flags the coach
  for admin review.
- **`complete` had no ownership check at all**, and completion is not neutral —
  it consumes a package credit and can charge the coach for a missing online
  plan. `completedBy` was a free string from the body, so a caller could stamp
  `"SYSTEM"` on a manual completion and make it read as the auto sweep. Nothing
  legitimate does that over HTTP (`BookingAutoCompletionScheduler` calls the
  service directly), so it is pinned rather than accepted, and the endpoint
  routes through a new `completeBookingAsCoach` that checks the booking against
  whoever is asking.
- **Session notes are private to the coach**, and the client could pass the
  coach's id to read what was written about them and to overwrite it.

All four resolve the coach from the session via `SessionOwnership`, exactly as
reschedule does. Admins keep the explicit-addressing bypass.

Verified live on seeded bookings, both parties signed in: the client is stopped
at the identity gate with 404 `"Not found."` on every endpoint, while the coach
passes it and is stopped only by business rules — and completing with
`{"completedBy":"SYSTEM"}` in the body stored `COACH`. 11 new tests in
`BookingActionOwnershipTest`, each refusal also asserting the service was never
reached. 43 → 54.

### 6c. Held payments refund out of escrow, not off the coach

Committed as `c98db36`, merged to `backend` as `9bd1e63`. Written in a
parallel session, then reviewed, re-tested (61 green on its own branch, 77 on
the merged tree) and committed here.

- **`PaymentServiceImpl.reverseSplit`** now branches on `settlementStatus`.
  HELD returns the money via `debitPlatform(clientRefund)`; RELEASED debits
  the coach and gym exactly as before. One place, and it covers all three
  refund paths.
- **`PaymentServiceImpl.releaseHeldPayment`** — a knock-on the fix itself
  created, not pre-existing. Once a partial refund can take money out of
  escrow, releasing `payment.getAmount()` on the later scan overdraws the
  platform, because `amount` deliberately never moves on a partial refund. It
  now debits `heldRemainder(payment)` = coach payout + gym payout, which
  equals `amount` until something is refunded, so unrefunded payments behave
  identically. **Anyone re-deriving this fix will hit this second.**
- **`PaymentRepository.countBySettlementStatus`** gained
  `AND p.status = 'COMPLETED'`. This one *is* pre-existing. A fully refunded
  HELD row holds nothing and can never be scanned, but still counted toward
  the admin dashboard's `heldPayments` — the exact false "something is stuck"
  signal that number exists to give.

`settlement_status` is deliberately **not** flipped on refund: a REFUNDED row
stays HELD, which reads oddly but is true — it was never released — and with
the count filtered it misleads nobody. Change it if you disagree.

Test: `EscrowRefundTest`, 7 tests, mocked `EarningsCreditService`, no DB.
Negative control was run: reverting `PaymentServiceImpl` alone fails exactly
4, and both `ReleasedSession` cases pass with and without the fix, which is
the evidence that released-payment behaviour is untouched.

Verified live too, on a seeded 200 EGP VISA booking through the real
`coach-cancel` endpoint with a bearer session, so `OwnershipGuard` was in the
path: platform 500 → 300, coach 0 → −100, client 0 → +200. The escrow returns
the 200, the client's credit nets it out, and the coach is left with only the
100 cancellation penalty instead of the −300 measured before the fix.

### 6d. Password reset no longer vends tokens

Committed as `b1a500a`.

`/api/auth/forgot-password` is public and returned the reset token in its
response body, so naming an email address was enough to take the account: ask
for the token, post it to `/reset-password`.

- The token never leaves the server unless
  **`fitlink.security.password-reset-expose-token`** is switched on. Off by
  default; local development only; the app logs a loud warning at boot when it
  is on, because the real risk is somebody setting it once and not noticing it
  travelled.
- **`PasswordResetDelivery`** is the seam for real mail. Its default
  implementation reports `isConfigured() == false`, and it deliberately does
  not log the token either. Wiring SMTP means providing another
  implementation — nothing in the service, controller or response shape moves.
- With no channel and the flag off the endpoint answers **503**, rather than a
  200 that lets the frontend's "check your email" screen promise mail that
  will never arrive. Identical for every caller, so it leaks nothing.
- **An enumeration oracle the old code thought it had closed** is gone. The
  two branches differed in message *and* in whether the token field was
  present, so either half told an unauthenticated caller whether an address
  was registered. One message now, for every outcome, and an unknown address
  mints nothing and invalidates no outstanding link.

Note the practical consequence: **password reset does not work for end users
right now**, by design, and that is the honest state rather than a regression.
It stays that way until somebody implements the delivery interface; see the
closed-items note under §6's table.


### 6e. The owner-id sweep — everything outside the path is now pinned

Committed as `410e5fe`. All **27** endpoints taking an owner id as a query
parameter or a body field were checked once each: **13 were open, 14 were
already safe.** This is the surface `OwnershipGuard` structurally cannot see,
because it reads path variables and nothing else.

**The lesson worth carrying:** "the service checks the id against the record"
is *not* sufficient on its own. It is only as strong as the set of people the
guard admits to that record. `bookingVisibleTo` resolves to the client, the
coach **and** the coach's gym manager, so on the rating endpoints the
counterparty could pass the client's real id — printed on the record they are
both looking at — and submit the client's rating of themselves. Identical in
shape to the coach-cancel bug in §6b. When auditing one of these, always ask
who else the path record admits.

Fixed: booking creation and both purchases (no path variable at all, and
`useCredit` spends the named client's balance); all four rating endpoints; the
three fitness-connection endpoints (new `SessionOwnership.requireOwnUserId`,
since a connection belongs to the account rather than to a profile); coach
inquiries; health-metric annotations (the check there was a *relationship*, not
an identity); and promo validation plus coach recommendations, both read-only
leaks.

Confirmed already safe, and deliberately unchanged: the four gym-led endpoints
whose body names a counterparty rather than the caller — reassign-coach,
invitations, class creation, assign-coach — are pinned by their gym path
variable; loyalty-perk and promo-code creation sit under `/api/admin/**` and
are ADMIN by route rule; the penalty appeal already checks the claimed user is
the charged party; and the waitlist endpoints were done in `861ff8f`.

> **That last clause was wrong, and cost a vulnerability.** `861ff8f` pinned
> the two *join* endpoints. `leave`, `confirm-slot` and `confirm-class` were
> not pinned, and the comment above them in the source claimed they were —
> which is why re-reading the file did not catch it. Closed 2026-08-30 in
> `98259ba`; see §6f.

The residual risk on the penalty appeal is worth naming: it is safe *because*
a charge is reachable only by the party charged. If a charge ever becomes
visible to a second party, it inherits the rating bug automatically.

### 6f. The waitlist offer actions (`98259ba`, 2026-08-30)

`leave`, `confirm-slot` and `confirm-class` took `clientProfileId` as a
required query parameter and handed it straight to the service.

`findOwnedEntry` *does* check ownership, which is why the file read as covered:
it refuses an entry that does not belong to the `clientProfileId` it was given.
But both halves came from the caller. That is self-consistency, not
authorisation — a victim's `entryId` together with the victim's own
`clientProfileId`, a matched pair readable by anyone who can see their waitlist
position, satisfied it exactly.

`confirm-slot` is the one that hurt: it reaches `createBooking` with a payment
method, so the request created a real, charged booking in the victim's name.

All three now resolve through `sessionOwnership.requireOwnClientProfile`. The
parameter is still accepted and is now optional — omitting it acts as the
caller. `WaitlistOfferOwnershipTest` drives the controller with a real
`SessionOwnership`; 6 of its 9 cases failed against the old code, and every
refusal asserts the service was never reached, so it proves nothing was booked
rather than only that an error came back.

### 6g. Role authorisation (`84e901f`, 2026-08-30) — Phase 2 of the security brief

Beyond four `hasRole("ADMIN")` matchers there was no role enforcement at all:
CLIENT, COACH and GYM_MANAGER were interchangeable everywhere ownership did not
happen to intervene. `RolePolicy` + `RoleGuard` close that; see the summary in
§4 and the two new documents:

- **[AUTHORIZATION_MATRIX.md](AUTHORIZATION_MATRIX.md)** — intent per resource
  and role, *including where the model is weak*. Read the closing section
  before trusting it: ADMIN is unconditional, coach relationships never expire,
  and role is bound to the account rather than the context.
- **[SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md)** — all 319
  endpoints with their role rule, ownership mechanism and source line.
  Generated from the compiled surface, so regenerate it rather than hand-editing.

`GET /api/clients/search` is what the gap cost: it browses every client by name
and gender, has no id in the path, and so no ownership rule applied — any
signed-in account could read the client directory, other clients included.
Verified both ways against a live instance: in `report` mode (the old behaviour
exactly) a CLIENT session gets 200 and another client's details; in `enforce`
it gets 403.

**Still open from the brief's own Phase 2 list:** nothing.

### 6h. Production configuration (`890771e`, 2026-08-30) — Phase 3 of the brief

**There was no production profile at all**, so deploying safely meant
remembering a list of settings. There is now
`src/main/resources/application-prod.properties`, active with
`SPRING_PROFILES_ACTIVE=prod`, and a gate that refuses to start without it.

> **A hard production blocker, found while writing that profile.**
> `spring.config.import` named `application-local.properties` **without**
> `optional:`. That file is gitignored, so it is not in a built image, and a
> mandatory import of a missing resource stops the context before anything else
> runs. **A deployed instance could never have started**, whatever environment
> variables were set — and the first deploy would have failed looking like a
> build problem. The import is optional now; `ConfigPresenceCheck` keeps the
> fail-fast local behaviour, scoped to non-production.

Also closed:

- **CORS could not express a production origin.** The list was hard-coded to
  localhost, private ranges and ngrok. A Cloudflare Pages deploy would have had
  reads work and every write refused as an invalid CORS request. Now
  `fitlink.security.cors.allowed-origins` (exact, https, required in prod) and
  `fitlink.security.cors.allow-dev-origins` (the patterns, off in prod).
- **CSP and Permissions-Policy** added — the two headers the brief asks for that
  were missing. HSTS, frame-deny, referrer-policy and nosniff were already there.
- **`ProductionSafetyCheck`** refuses to boot the prod profile with any
  development bypass on, listing every problem at once. It is an
  `EnvironmentPostProcessor`, not a bean: as a `@PostConstruct` it lost its
  message to whichever bean failed first.

**If a deploy fails with "Refusing to start", read the list it prints** — it
names each setting and what it would have caused. Fix the configuration; do not
remove the check.

Rehearsed both ways under the prod profile: a bad config refuses with its
checklist, a correct one boots, plain HTTP gets 302 and `X-Forwarded-Proto:
https` gets 401.

**One caveat worth carrying:** `forward-headers-strategy=framework` trusts
`X-Forwarded-*` from whatever connects to the app. That is safe only while
Railway's edge is the sole ingress. If the app ever becomes directly reachable,
a client can forge `X-Forwarded-Proto: https` to defeat the HTTPS requirement,
and `X-Forwarded-For` — which the login rate limiter keys on — becomes
spoofable.

New reference: **[SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md)** —
authentication, the three authorisation layers, transport, CORS, the
Railway/Neon/Pages requirements, and a closing table of what is **not** built.

**Phase 8 remains untouched** — no provider abstractions for payment, email,
SMS or storage. Four of the brief's six
documents exist; `SECURITY_REVIEW.md` and `PAYMENT_INTEGRATION_READINESS.md`
belong to those phases.

### 6i. The money paths (`a36b325`, 2026-08-30) — Phase 4 of the brief

**The concurrency tests found two real bugs.** Both were written first and both
failed against the code as it stood:

- **A held payment could be released twice.** 3 of 200 rounds, worst case
  paying out 400.00 against a 200.00 payment. `releaseHeldPayment` read
  `settlementStatus`, decided, then wrote — so two threads both saw HELD and
  both credited the coach.
- **Two concurrent 50% refunds returned 410.00 against a 200.00 charge.** A
  refund is a read-modify-write over the payout columns and each reader saw the
  same stale remainder.

Neither was hypothetical: each request is its own transaction, `Payment` has no
`@Version`, nothing locked the row, and a QR scan can be retried or duplicated.

Fixed at the database. `PaymentRepository.claimForRelease` is a **conditional
UPDATE** — the "is it still HELD?" predicate runs in the same statement that
changes it, so exactly one caller gets a 1 back. The three refund paths read
through **`PESSIMISTIC_WRITE`** finders (`findBy…ForUpdate`), because a refund's
new values depend on the old ones and a percentage, which a conditional UPDATE
cannot express. No schema change for either.

> **If you touch `releaseHeldPayment`, the guard is `claimForRelease`, not the
> `settlementStatus` check above it.** That check is a cheap early-out for the
> ordinary case. Deciding on it is exactly the bug that was fixed.

**What the tests prove, and what they do not.** The suite has no database, so
both primitives are *modelled* — the conditional UPDATE as a compare-and-set,
the row lock as mutual exclusion — and what is established is that the service
is correct **given** them. That the primitives hold is Postgres's job and
nothing here checks it. The same is true of the unique booking-slot constraint
and `lockSingleton()`. **A green suite is not evidence the money paths are
concurrency-safe end to end.**

The other three files passed first time, which is worth recording as a result:
`MoneyConservationTest` (the client is owed exactly what was taken back, swept
across the amounts and percentages where rounding bites), `EscrowReleaseTest`
(duplicate release, release after refund, partial-refund-then-release) and
`PenaltyLedgerTest` (a penalty is a transfer — the client loses exactly what
the coach gains).

**Not done in Phase 4: §19 idempotency.** Release is now idempotent via the
claim, penalty payoff is idempotent and tested, and refunds are capped — but
there is **no idempotency-key mechanism** for purchase, booking creation, class
registration, or a payment webhook. It needs a key table, a migration and
wiring into four purchase paths, and it belongs with the `PaymentProvider`
abstraction in Phase 8, whose webhook handler is its main consumer.

### 6j. The QR credential path (`7d857a6`, 2026-08-30) — Phase 5 of the brief

**No defects found.** The design in [SECURITY-QR.md](SECURITY-QR.md) held
everywhere it was pushed on; 49 cases across three files all passed first time.
The value here is coverage, not a fix — worth saying, because a phase that
changes no production code can otherwise look like it did nothing.

What is now pinned: 1000 mints all distinct; a token signed with a **different
key** refused (which is what makes key rotation a real emergency lever); an
edit at **every character position** refused; spliced MACs, truncation and
version downgrade all returning the same uniform `false`, so no rejection is an
oracle. The state machine (revoked / used / expired). The holder can **never**
redeem their own credential, and an independent coach's session admits no gym.
Eight threads racing one credential over 200 rounds, exactly one winner.

> **One test is subtler than it looks.** The *order* of the checks is pinned —
> revoked and expired are both reported ahead of not-authorised, so a refusal
> never reveals whether the scanner would otherwise have been allowed. A later
> tidy-up that reorders them turns every refusal into an information probe, and
> without that test nothing would catch it.

**A documentation correction.** The threat table's concurrency row already read
"Verified under test" when no QR test existed anywhere in the repo. It is true
now, and SECURITY-QR.md has a new section separating what actually runs from
what is still only asserted — **rate limiting, the audit trail,
impossible-travel detection and the TTL values have no tests at all.**

**The two halves of settlement.** A scan that loses the redemption race must
also not release escrow. `QrCredential.@Version` guards the credential;
`claimForRelease` (§6i) guards the payment. Consuming the credential once does
not by itself stop a second settlement attempt arriving by another route, so
both are needed — if you change one, look at the other.

### 6k. Documents and URLs (`e432f94`, 2026-08-30) — Phase 6 of the brief

> **"FitLink has no file upload" was true of the architecture and false of the
> data**, which is exactly why it survived several audits. A coach's
> certification arrives as a base64 `data:` URL in a JSON field and is written
> to an unbounded `TEXT` column. That is an upload; travelling as JSON rather
> than multipart changes nothing about what it is.

And `POST /api/auth/register/coach` is **public** by necessity, so an anonymous
caller could write an arbitrarily large blob of anything into the database,
repeatedly, with no account. Spring Boot puts no ceiling on a JSON body by
default and none was configured.

- **`StoredDocumentPolicy`** — 5 MB cap, checked against the *encoded* length
  before decoding so an enormous string never gets a decoded copy allocated;
  and the file's own **magic bytes** must match its declared type. A `data:`
  URL states its own MIME and the sender writes it, so a file claiming
  `application/pdf` whose bytes begin `<script>` is stored XSS waiting for a
  renderer — and the renderer will be an admin's browser during document
  review. `text/html`, `image/svg+xml` and `application/javascript` are refused
  outright; SVG is a script container, not an image.
- **`StoredUrlPolicy`** — the five pointer fields (`profile_image_url`,
  `photo_image`, `cover_image`, `panorama_image`, `google_maps_url`) restricted
  to http/https, plus loopback, RFC 1918 and the cloud metadata endpoints.

> **The address half guards a fetch that does not happen yet, on purpose.** A
> thumbnailer, link preview or PDF export embedding a coach photo would each
> turn a stored `169.254.169.254` into credential theft, and none would look
> like a security change while being written. It matches literal hosts and does
> **not** resolve them — whoever adds the first server-side fetch of one of
> these fields must resolve-and-check *at the point of fetch*.

**SSRF audit: no risk in the current code.** One outbound client, destinations
are compile-time Strava constants, and nothing fetches any stored URL.

Also corrected a test from §6j. Its every-position tamper sweep was
intermittently wrong: a 16-byte MAC is 22 base64 characters carrying 128 bits,
so the final character's low 4 bits are unused and several values decode to the
identical MAC. Base64's property, not a weakness, and harmless because lookup
is by exact SHA-256. Recorded in SECURITY-QR.md because it means **the token
string is not canonical** — which matters to anyone rate-limiting or
deduplicating scan events by it.

New reference: **[FILE_SECURITY.md](FILE_SECURITY.md)** — the R2 target
architecture, public/private split, file authorisation model, upload
validation, the 360-tour isolation rule, the SSRF audit, and what is still
open.

### 6l. Observability (`36f14cf`, 2026-08-30) — Phase 7 of the brief

Three things that did not exist: a way to follow one request across layers, a
record of what happened, and any error monitoring at all.

- **`CorrelationIdFilter`** — every request gets an id, in the MDC, on every
  log line, echoed as `X-Request-Id`, tagged onto every Sentry event and
  recorded in every audit entry. A user quoting the header from a failed
  request leads straight to their own log lines.
- **`AuditLog`** — structured `key=value` entries on a dedicated
  `fitlink.audit` logger. Wired into login success/failure, authorisation
  denials, escrow release and every refund path.
- **Sentry** — off without a DSN, so development and the test suite are
  unaffected. `SentryConfig` scrubs explicitly.

> **The `X-Request-Id` header is untrusted input.** A caller supplies it and it
> goes straight into a log file, so a newline in it would let them write their
> own log lines — including plausible-looking audit entries. Anything outside a
> conservative alphabet is **replaced**, not rejected: the header is a
> convenience and refusing a request over it would turn a cosmetic problem into
> an outage. It is cleared in a `finally` because Tomcat reuses threads, and an
> inherited id makes the logs *confidently wrong*, which is worse than having
> none.

**Redaction is the writer's job, not the caller's.** `AuditLog` redacts by key
*and* by value shape — a run of 40+ token-alphabet characters is replaced,
because a session token, a QR credential and a reset token all look like that,
and passing one under an innocent key is easy and invisible. A `data:` URL
becomes `[document]`.

**One deliberate PII exception:** a *failed* login records the email address,
because detecting credential stuffing against a particular account needs it.
Successes record the user id instead.

**QR redemption was already audited** and is left alone — `QrAuditService`
writes `qr_scan_events` rows, which is durable in a way log lines are not.

**Sentry never sees 4xx.** The brief's 0.3% target is a *server*-error target;
counting expected 401s would bury the signal under how many people mistype a
password. The `Authorization` header, cookies and the whole request body are
scrubbed before send — that header is a **live bearer token**, and this is the
one integration where a mistake is irreversible.

**Still to do, in the Sentry UI rather than in code:** an alert on the 5xx rate
crossing 0.3%, an alert on database-connection failures, and a release marker
per deploy.

---

### 6m. The integration suite (2026-09-02)

The suite that puts the database primitives in front of a real database, and
the overbooking bug it found on its first run.

**Where it lives.** `src/test/java/com/example/fitlink/it` — nine scenarios in
twenty-six tests, plus `it/support` (base class, fixtures, a stub scheduler). The
context runs on a real port, because `IdempotencyIT` has to go over HTTP.
`src/test/resources/application-it.properties` points at the throwaway
database and carries two committed, deliberately worthless test keys so the
suite does not borrow whichever developer's real ones are on the classpath.

**Running it.** `./mvnw -Pit verify`, once `fitlink_it` has been provisioned
(§0.1). `./mvnw test` is unchanged — no database — because
Surefire does not match `*IT.java` and Failsafe only exists inside the `it`
profile.

**What each test verifies, and how it was proved able to fail.** Every one was
run against a deliberately broken tree first; a test that cannot fail is worth
nothing here.

| Test | Primitive | Reverted to | It then |
|---|---|---|---|
| `EscrowReleaseConcurrencyIT` | `claimForRelease` | read-then-write | paid **1600.00** on a 200.00 payment (8 threads) |
| `RefundConcurrencyIT` | `findByBookingIdForUpdate` | `findByBookingId` | promised the client 200.00 while only 100.00 came off the payment |
| `QrRedemptionConcurrencyIT` | `QrCredential.@Version` | no `@Version` | settled **8 of 8** scans of one credential |
| `BookingSlotConcurrencyIT` (same client) | `uq_bookings_slot_client` | index dropped *and* lock removed | booked one client into one seat twice |
| `BookingSlotConcurrencyIT` (two clients) | *nothing existed* | — | **failed on first run** — see below |
| `DuplicatePurchaseConcurrencyIT` ×3 | *nothing existed* | — | **failed on first run** — see §6n |
| `CardMoneyBeforeSeatIT` ×2 | `@Transactional` atomicity | — | (asserts a guarantee rather than a primitive) |

**The bug it found.** A slot seats `max_clients` people, and
`SlotCapacityService.isFull` counts live bookings and pending reschedule
proposals against that number. Counting and then inserting is a read-then-write,
and — unlike the same-client case, which `uq_bookings_slot_client` refuses
outright — **no constraint can express "at most N rows"**. Two clients arriving
together for the last seat both counted it free and both got it. Two bookings
on a one-seat slot, reproduced on the first run of the test.

**The fix.** `AvailabilitySlotRepository.findByIdForUpdate` — a
`PESSIMISTIC_WRITE` read of the slot row, taken *before* the capacity check and
held to commit, in the two places a seat is reserved: `createBooking` and the
reschedule-proposal path. Whoever holds the lock is the only one counting; the
loser recounts after the winner commits, by which time the seat is visibly gone.
Code only — no schema change, so no new `phase_*.sql`.

**A side effect worth knowing.** The lock also makes `createBooking`'s
`existsLiveBySlotIdAndClientId` check sound, so the same-client case is now
guarded twice. Verified: with the lock in and `uq_bookings_slot_client` dropped,
that test still passes. The index is a backstop now rather than the only thing
holding the line.

**Three traps the suite is written around**, all of which would have made it
pass for the wrong reason:

- **`@Transactional` on a test hides every race** — one test transaction
  serialises all the threads. Nothing here is transactional; each thread opens
  its own through `IntegrationTestBase.inTransaction`, which is what a request
  does.
- **"Total refunded ≤ the amount" is not the invariant.** Two concurrent 50%
  refunds cannot exceed the amount whether or not the lock is there. What breaks
  is conservation: what the client is promised must equal what came off the
  payment *and* off the coach. That is what `RefundConcurrencyIT` asserts.
- **The eight `@Scheduled` sweepers fire once at context startup.** A write
  nobody asked for landing mid-race is how a suite gets disabled rather than
  fixed, so `NoBackgroundJobs` swaps in a `TaskScheduler` that accepts every
  task and runs none. A ninth scheduler is covered automatically.

**The safety rail.** `IntegrationTestBase` truncates all 80 tables before each
test, so it asserts the connection's catalog is `fitlink_it` and refuses to run
otherwise. One stale environment variable is all that stands between that
truncate and the developer's own database.

**One thing this makes slightly worse, stated plainly.** `createBooking` now
holds the slot lock across the whole transaction, including the
`platform_account` lock `recordSessionPayment` takes later — so its order is
slot → platform. `cancelBooking` runs the refund first and updates the slot
afterwards: platform → slot. That inversion is **pre-existing** (createBooking
already wrote the slot via `refreshFullFlag` before recording the payment), and
this change widens the window rather than creating it. Postgres detects such a
cycle and aborts one transaction with a deadlock error rather than hanging, and
nothing has been observed. A lock-ordering pass over booking / cancel /
reschedule / waitlist is worth doing before real traffic; it was out of scope
here and is not a reason to leave the overbooking race in.

**Not covered, and worth saying.** `lockSingleton()` on the platform balance is
exercised incidentally by the two money tests but has no test of its own. The
suite is four scenarios, not a general integration suite — nothing here tests an
HTTP layer, a controller, or authorisation end to end.

---

### 6n. Purchases, cash, and the duplicate rules (2026-09-02)

Asked: does card money reach the admin's credit before a seat is written; does
cash write the seat and raise a pending payment cleared by the scan; and can
anything be bought twice. Most of it was already built. One thing was not.

**Admin's My Credit exists and is the escrow.** `platform_account`, one row,
id 1 — read-only at `GET /api/admin/credit`, which returns the balance plus how
many held payments and held memberships make it up. Every card purchase lands
there first and moves to the coach or gym only on the QR scan:

| Bought | How it is held | Released by |
|---|---|---|
| Session | `payments.settlement_status = HELD` | `settleSession` |
| Class place | `payments.settlement_status = HELD` | `settleClass` |
| Package | `payments.settlement_status = HELD` | `settlePackage` |
| Membership | `client_memberships.settlement_status = HELD`, credited straight to the platform — no `payments` row, because the gym keeps 100% and there is no split to record | `settleMembershipEntry` |

**"Write the seat after the card payment" is already the behaviour, and cannot
be written the way it reads.** `chk_payments_shape` requires a `payments` row to
name its booking, registration or package, so the payment row is not insertable
until the thing it pays for exists — the row order is fixed by the schema. What
delivers the guarantee is that both are in one transaction: if the escrow credit
throws, the seat never existed. `CardMoneyBeforeSeatIT` asserts exactly that by
making `creditPlatform` fail and looking for wreckage — no booking, no payment,
no credential, no seat. It is the only test in the package that mocks anything.

> **This guarantee is free today and will not be under Phase 8.** Taking money
> becomes an external call a rollback cannot undo. A seat reserved against a
> charge that later fails will need a compensating action, and that is a design
> decision for the provider work, not something the transaction gives you.

**Cash was already the shape asked for**, for all four, and the scan is what
clears the pending entry:

| Bought | Row at choose-time | Pending list | Cleared by the scan |
|---|---|---|---|
| Session | PENDING | coach + gym | `settleSession` → `confirmSession` |
| Class place | PENDING | gym | `settleClass` → `confirmClass` |
| Package | PENDING | coach + gym | `settlePackage` → `confirmPayment` |
| Membership | PENDING | gym | `settleMembershipEntry` → `confirmPayment` |

The membership is the odd one: no credential is minted at purchase. Its QR is
the gym-entry pass, minted on demand by `QrHolderController`, and
`issueMembershipEntry` sets `CONFIRM_CASH` while the purchase is still PENDING —
so the first entry scan is what confirms the cash. Different lifecycle, same
outcome.

**The duplicate rules all existed. Two of them did not hold.** Every rule was
already written; the question was whether anything enforced it:

| Rule | Enforced by | Race-safe |
|---|---|---|
| One booking per (slot, client) | app check + `uq_bookings_slot_client` + the slot lock (§6m) | yes |
| One registration per (class, client) | app check + a unique constraint | yes |
| One active package per coach | `hasActivePackageWithCoach` | **no** |
| One active package-or-membership per gym | `hasActivePurchaseAtGym` | **no** |

The last two are count-then-insert with **nothing in the schema behind them** —
there is no unique constraint on `client_packages` or `client_memberships`, and
none could express the rule anyway: "active" depends on expiry, on sessions
remaining and on bookings already made against the package. That is a query, not
a predicate an index can hold. A double-tapped Buy button bought twice.
`DuplicatePurchaseConcurrencyIT` reproduced all three variants, including the
cross-table one — a package and a membership at the same gym, neither a
duplicate within its own table.

**The fix** is `ClientProfileRepository.findByIdForUpdate`: the buying client's
own row, locked before the rule is evaluated and held to commit, taken by
**both** `ClientPackageServiceImpl.purchase` and
`ClientMembershipServiceImpl.purchase`. It has to be the same lock in both, or
the cross-table case slips between them. The client row is the right thing to
lock — it is what all three rules are about — and it costs nothing to anyone
else, since two different clients never contend. Code only, no schema change.

This is the same shape as §6m, and the same shape idempotency takes in §6q. Worth noticing that three separate bugs in two days have been
"the rule is written, nothing enforces it under load". **When adding a rule of
the form "you already have one of these", the check is not the enforcement.**

---

### 6o. A package that covers both formats (2026-09-02)

Two things asked at once: confirm that holding a gym-affiliated coach's
in-person package blocks buying their online one, and give independent coaches
a package that covers both.

**The block is real, and it is two rules deep.** `hasActivePackageWithCoach`
refuses a second active package with the same coach regardless of format, and
`hasActivePurchaseAtGym` refuses one with *any* coach at that gym, membership
included. So a client holding the gym-placed in-person package cannot buy that
coach's online one — nor any other package at that gym.
`PackageDeliveryIT.GymAffiliatedCoach` pins both halves of it.

**Which is exactly why the both-formats option had to exist.** The rules are
right — they stop a client stacking claims on one coach — but together with a
boolean `is_online` they meant somebody who wanted the gym some weeks and video
others simply could not have it. One package covering both, drawing on one pool
of credits, is the way through.

**`PackageDelivery { IN_PERSON, ONLINE, BOTH }`** replaces
`CoachPackage.isOnline`. `covers(sessionIsOnline)` is the single place the
question is answered, and both spenders now ask it: `requireValidCredit` when a
booking draws on the package, and `RescheduleServiceImpl.coversMode` when a
session moves between formats (a BOTH package covers the move either way, at no
charge — the client already paid for both).

**BOTH is independent coaches only**, and that is a rule about who owns the
sale. A gym-affiliated coach's in-person packages are placed by the gym, on the
gym's floor and on the gym's revenue share; their online packages are their own.
One package spanning both would be half each, with no answer to who sold it or
how a session splits. `CoachPackageServiceImpl.create` refuses it with that
reason; `createForGymCoach` writes `IN_PERSON` whatever the request said.

**Schema.** `phase_am_package_delivery_mode.sql` adds `delivery_mode`, backfills
it (`is_online = true` → `ONLINE`, false → `IN_PERSON`; nothing becomes `BOTH`),
adds the CHECK, and **drops `is_online`**. Dropped rather than kept in step:
two columns saying overlapping things is how they come to disagree, and there is
no honest `is_online` value for BOTH.

> **Applied everywhere, 2026-09-02** — `fitlink_it`, the baseline, and `deeebb`.
> The dev database's 3 existing packages carried across (2 ONLINE, 1 IN_PERSON,
> none BOTH) and the app boots against it with no schema-validation error. Any
> *other* database still needs:
>
> ```
> psql -h <host> -p <port> -U <user> -d <db> -v ON_ERROR_STOP=1 \
>      -f src/main/resources/db/phase_am_package_delivery_mode.sql
> ```

**The API keeps `isOnline`, derived.** Requests read `deliveryMode` first and
fall back to `isOnline`; responses carry both, with `isOnline` true only for
`ONLINE`. A BOTH package therefore reports `isOnline: false` to a client that
has not been updated — understating what it covers rather than overstating it,
which is the harmless way round.

**Frontend** (`fitlink--frontend`): `src/lib/packageDelivery.ts` holds the
label, the accent and the `coversSession` check; the coach's package form offers
three choices instead of two (independent coaches only); and the badge sites —
coach packages, My Packages, coach detail, package pay, gym packages — read
`deliveryMode`. The one that mattered most is `ConfirmBooking`: it filtered
usable packages with `p.isOnline === sessionIsOnline`, which would have hidden
every BOTH package from every in-person booking. `deliveryMode.both` added to
en and ar.

**Verified:** unit and integration tests green, and driven in the browser
(§6p); `tsc --noEmit` and `vite build` clean; en/ar parity unchanged.

---

### 6p. Two 403s found by actually opening the screens (2026-09-02)

`phase_am` was applied to `deeebb` and the both-formats package (§6o) was
driven end to end in the browser: the coach's three-way delivery choice, a BOTH
package created and saved, the client buying it, and the same purchase paying
for an in-person session **and** an online one — 10 credits, then 9, one pool.
That worked. What the exercise turned up was two unrelated broken endpoints.

**The client's "Book a Session" panel answered 403 for everybody.**
`GET /api/coaches/*/availability/all` — US-43a, the list including taken slots
so a client can join a waitlist — had no rule of its own in `RolePolicy`. The
rule above it, `GET /api/coaches/*/availability`, matches a **single segment**,
so `/all` fell through to the `rule("/api/coaches/**", COACH)` catch-all and was
claimed for coaches. A client could not see any coach's slots at all.

**A coach's portfolio never rendered for a client**, the same way, and it was
closed twice over: no `ANY` rule in `RolePolicy`, and `portfolio` missing from
`OwnershipGuard.PUBLIC_COACH_READS`. Both now allow the **GET** only —
`isPublicRead` is gated on the method, so adding and deleting photos are still
the coach's alone.

**This is exactly the debt §0.1 predicted**, quoted there before either was
found: *"A policy entry that is wrong in the strict direction produces a 403 on
a working feature."* Worth being precise about why the existing tests missed it.
`RolePolicyCoverageTest` asserts every endpoint **has** a rule. Both of these
had one. It was the wrong one, and no unit test can know that — only opening the
screen can.

**The shape to watch for:** a single-`*` pattern does not cover a deeper path.
Any client-facing endpoint one level below one of the `ANY` reads needs its own
rule, or the owner's catch-all takes it. `RoleGuardTest.PublicCoachReads` now
pins both, including that the writes underneath stay refused.

**The other 89 screens were closed by §6s**, which did the same job
mechanically rather than by clicking, and found five more.

**Test accounts left in `deeebb`** by this exercise, additive and easy to spot:

| | |
|---|---|
| coach | `delivery-verify-coach@example.test` (user 44, coach_profile 6, approved by hand) |
| client | `delivery-verify-client@example.test` (user 45, client_profile 12) |
| data | coach_package 7 "Train Anywhere 10" (BOTH), client_package 5, slots 499/500, bookings 20/21 |

Both passwords are `VerifyPass123!`. Delete them when they stop being useful;
nothing else references them.

---

### 6q. Idempotency (2026-09-02) — brief §19

`Idempotency-Key` on the five endpoints where executing twice costs money or
takes a seat: `POST /api/bookings`, `/api/client-packages/purchase`,
`/api/client-memberships/purchase`, `/api/classes/*/registrations`,
`/api/payments`.

**What it is for, and how it differs from §6m/§6n.** Those two put row locks
behind rules the domain already had — one seat per slot, one active package per
coach — so a race cannot slip past a check. This is the other problem: a
*retried* request doing legitimate work twice. Two bookings on two different
slots break no rule, and no lock can tell them from two genuine ones. Only the
client knows the second was the same attempt, so only the client can say so.

**The mechanism.** `common/idempotency`, four small classes:

| | |
|---|---|
| `IdempotencyFilter` | the HTTP half — path list, fingerprint, replay, capture |
| `IdempotencyService` | the decision: Proceed / Replay / StillRunning / BodyMismatch |
| `IdempotencyStore` | the four transactional operations |
| `IdempotencyKey` | the row, and the claim |

The claim is an INSERT against `uq_idempotency_key_user`. It wins or it
conflicts, decided inside the statement — the same shape as `claimForRelease`.

**Four things that are load-bearing, three of them from the brief:**

1. **Scoped to the user.** A global key would let one client replay another's
   response by guessing one.
2. **The fingerprint is SHA-256 of the raw body.** Same key, different body →
   **422**, never a silent replay of the wrong answer.
3. **`IN_PROGRESS` → 409.** A duplicate that arrives while the first is still
   running is told to wait rather than executing.
4. **No key ⇒ no change.** Opt-in, so nothing breaks before the frontend sends
   one.

**Three decisions the brief left open:**

- **A filter, not a wrapper.** It needs the raw request body to fingerprint and
  the raw response body to store, and a controller wrapper has neither. Cost: it
  runs *before* `RoleGuard`, so a request those refuse claims a key and releases
  it a moment later. Untidy, harmless, and better than teaching the filter the
  authorisation rules.
- **A failed attempt releases its claim** (the row is deleted) rather than
  storing the failure. A client retrying after a 500 wants the work done, not a
  preserved error forever. There is deliberately no FAILED state.
- **A 2xx body over 64 KB also releases**, with a warning logged. It cannot be
  replayed faithfully and pretending otherwise is worse than the duplicate.

> **The trap that cost the most time, and it is not obvious.** Catching the
> unique-violation *inside* the claim's `@Transactional` method does not work:
> the violation has already marked that transaction rollback-only, so returning
> normally fails the commit with `UnexpectedRollbackException` — an error with
> no visible connection to its cause. The exception has to leave the
> transactional method and be caught outside, which is why `IdempotencyStore.claim`
> throws and `IdempotencyService.begin` catches. Both carry the note.

**Schema.** `phase_an_idempotency_keys.sql`, applied to `fitlink_it` and
`deeebb` and folded into the baseline. The amended baseline was restored into an
empty database and diffed against one built from the phase files: **columns,
indexes and constraints all identical**, 79 tables each.

**Frontend.** `api.postIdempotent`, `newIdempotencyKey()` and a
`useIdempotencyKey` hook; twelve call sites across ClassPay, CoachDetail,
ConfirmBooking, GymDetail, PackagePay and Pay now send a key. The key is
generated **per attempt, not per request** — one inside the submit handler
would be new on the second tap and protect nothing — and `reset()` on failure
keeps a retry that changes the body (card to cash, a promo added) from meeting
its own 422.

**Retention: nothing prunes `idempotency_keys` yet.** One row per key-carrying
request, unbounded. There is an index on `created_at` ready for a sweep of
COMPLETED rows older than a day or two; do it before the table matters.

**Verified.** Five integration tests over real HTTP (`IdempotencyIT`), which is
the only way to test a filter — replay, 422 on a changed body, two keys are two
attempts, absent key unchanged, and two simultaneous copies resolving to one
201 and one 409. Three of them fail with the filter disabled; the two that
assert *unchanged* behaviour correctly pass either way. Then driven in the
browser: the real purchase screen sent a key, the row was stored `COMPLETED`
with its 201 and body, replaying it returned that response with **no second
package and no second payment**, and a genuinely new key executed and released
its claim.

---

### 6r. Provider abstractions (2026-09-02) — Phase 8

Four seams, four defaults that admit to being defaults, and a payment webhook
that verifies what it is told. **No vendor is integrated, and that was the
requirement** — the brief is explicit that building Paymob, email or SMS was
not the job. The job was that building them later must not mean rewriting
booking, class, package, membership, penalty, escrow or ledger logic.

**Where it lives.** `com.example.fitlink.provider`, with the rule stated in its
`package-info`: *no class outside this package may import a vendor SDK.*

| Interface | Default | Consumer today |
|---|---|---|
| `PaymentProvider` | `MockPaymentProvider` | the webhook endpoint |
| `StorageProvider` | `InMemoryStorageProvider` | none — waits on R2 (FILE_SECURITY §4) |
| `EmailProvider` | `UnconfiguredEmailProvider` | **password reset**, via `EmailPasswordResetDelivery` |
| `SmsProvider` | `UnconfiguredSmsProvider` | none, deliberately |

**Password reset is the one that actually changed.** Its seam already existed
(§6d); what was missing was something behind it. It now defers to
`EmailProvider`, so wiring a mail provider makes reset work with no edit to the
service, the controller or the enumeration-safe response shape. Until then
`isConfigured()` is false and the endpoint answers 503, exactly as before.

**How a real provider displaces a mock.** `ProviderDefaults` is an
`@AutoConfiguration` with four `@Bean @ConditionalOnMissingBean` methods.
Registering a real bean anywhere stands the default down; no file here changes.

> **The trap, and it cost a context startup to find.**
> `@ConditionalOnMissingBean` is **only dependable in auto-configuration.** The
> first attempt put it on the four defaults as scanned `@Component`s, and the
> context failed to start with *no* `PaymentProvider` bean at all — the
> condition was evaluated against a half-finished registry. Auto-configurations
> are processed after every user bean, which is the ordering the condition
> needs. The class comment says so.

#### The webhook — brief §21, all four, each revert-proofed

`POST /api/payments/webhook`, public because a gateway has no session and
cannot be given one. Public means unauthenticated, not unverified: its
credential is the signature over the body.

| Requirement | Where | Removing it fails |
|---|---|---|
| Signature verification | `MockPaymentProvider.parseWebhook`, HMAC-SHA256 over the raw bytes, constant-time compare | `unsignedIsRefused`, `tamperedBodyIsRefused` |
| Replay / idempotent handling | `uq_provider_events_provider_event` — the insert is the claim | `replayIsHandledOnce`, `concurrentReplayIsHandledOnce` |
| Amount verification | against what the application recorded, not what the callback asserts | `wrongAmountIsRejectedButAcknowledged` |
| Currency verification | against `fitlink.payments.currency` | `wrongCurrencyIsRejected` |

Checked by breaking each one and watching the named tests fail, then restoring.

**Two things about this endpoint that read as bugs and are not:**

- **It takes `byte[]`, not a DTO.** A signature is over bytes. Letting Jackson
  parse first and verifying against the re-serialised result verifies a
  signature over something the sender never signed — and Spring will happily
  bind a record here, so the mistake is invisible.
- **It answers 200 to callbacks it refused on their merits.** A gateway treats
  a non-2xx as "resend", for hours. A wrong amount is not a transport failure
  and resending will not fix it, so it is recorded, audited and acknowledged.
  Only a *verification* failure gets a 400 — that one is not from the provider.

**It does not move money**, deliberately. The money model records a payment at
purchase, splits it then, and holds it until the QR scan; a gateway confirming
a charge does not change whose money it is. Making purchases gateway-first is a
coherent alternative and a much larger change —
[PAYMENT_INTEGRATION_READINESS.md](PAYMENT_INTEGRATION_READINESS.md) §4 puts
that decision, and the compensating action a real gateway will need, in front of
whoever wires Paymob rather than letting it be arrived at by accident.

**The mock signs for real.** A mock that accepted any callback would let all
four requirements be implemented wrongly and still pass. It charges nothing and
`isConfigured()` is false; the HMAC is genuine.

**Schema.** `phase_ao_provider_events.sql`, applied to `fitlink_it` and
`deeebb`, folded into the baseline, and the amended baseline diffed identical
against a phase-built database on columns, indexes and constraints.

> **Why `provider_events` is not `idempotency_keys`.** Reusing it was the
> obvious move and it is wrong twice. That table's `user_id NOT NULL REFERENCES
> users(id)` is the property §6q exists to hold, and a webhook has no user — so
> reuse means making it nullable, which weakens exactly that. It would also
> break the dedupe: Postgres treats NULLs as distinct in a unique index, so two
> webhooks with the same event id would both insert. Two tables, one mechanism.

**The seam is tested, not just documented.** `ProviderSeamTest` fails if any
class outside the package names a concrete provider — verified by naming
`MockPaymentProvider` in `PaymentServiceImpl` and watching it fail. Its
vendor-import half cannot bite until an SDK is on the classpath (the compiler
refuses first); it is written now because that is the moment it becomes the only
guard, and nobody adds one in the same commit as the shortcut.

**Documents.** `SECURITY_REVIEW.md` and `PAYMENT_INTEGRATION_READINESS.md`
complete the brief's set of six. `SECURITY_ARCHITECTURE.md` §9 was refreshed —
three of its "not built" rows are now built, and a row for the role-policy
verification debt was added, which is the largest thing actually outstanding.

---

### 6s. The other 89 screens, without opening any of them (2026-09-02)

§6p's two 403s were found by opening two screens. The obvious next step was to
open the remaining 89. That is the wrong shape of work: a day of clicking,
proving nothing the next commit cannot undo, and only as good as whoever
remembers to reach the tab behind the modal with the right data loaded.

**The question answers statically.** The router says which role's
`ProtectedRoute` reaches each screen; the screen's import closure says which
`src/api/` functions it can reach; those functions say which method and path.
`tools/extract-call-surface.mjs` (frontend) walks that and emits every
`(role, method, path)` the app can issue — **392 of them, across all 85 routed
screens** — into `src/test/resources/frontend-call-surface.json` here.
`FrontendCallSurfaceTest` resolves each through the real `RolePolicy` and fails
on any call `RoleGuard` would refuse. It runs in about a second, every build.

```bash
npm run call-surface     # in the frontend repo; rewrites the snapshot here
```

**Forgetting to run it is caught by CI.** `.github/workflows/call-surface.yml`
on the `frontend` branch regenerates the surface and diffs it against the copy
on `backend`, failing with the calls that appeared or vanished. Without it the
snapshot rots silently — the test's floors only catch a file that has lost most
of its content, not one that is a screen or two behind. The generator sorts its
walk and orders rows totally for this job's sake: `readdir` order is the
filesystem's and differs between a Mac and CI's Linux, which would have made the
check diff against itself.

Because the two branches check each other, **push `backend` before `frontend`**
when a change touches both. The other order leaves the workflow comparing
against a snapshot that has not landed yet.

**Five more wrong entries**, on top of §6p's two — the same shape every time, a
rule that existed and named the wrong party:

| Endpoint | Was | Now | What settled it |
|---|---|---|---|
| `POST /api/bookings/*/reschedule-requests` | `CLIENT` | `CLIENT_OR_COACH` | `rescheduleRequestVisibleTo`: "proposed by either and approved by the other". The GET one line below already had both |
| `/api/reschedule-requests/**` | `COACH` | `CLIENT_OR_COACH` | the other half of the same handshake — a client approving a coach's proposal was refused outright |
| `PATCH /api/bookings/*/confirm-assignment` | `COACH` | `COACH_OR_GYM` | the gym's pending-assignments button calls this **or** `reassign-coach`, which was already `GYM` |
| `PATCH /api/classes/*/registrations/*/attend` | `COACH_OR_GYM` | `ANY` | the controller: "US-13b — client confirms they attended, unlocking the gym rating step" |
| `/api/health-metrics/*/annotations` | `CLIENT` (family) | `CLIENT_OR_COACH` | the POST takes its author from `requireOwnCoachProfile`, so under `CLIENT` **nobody at all** could call it |

The last one is worth the extra second: it was not a screen refused, it was an
endpoint that could not be reached by any role — the client refused by the
controller, the coach refused by the guard. Coverage was green throughout.

`RoleGuardTest.SharedWorkflows` pins all five directly, including the writes
either side of them that must stay refused, so the snapshot is not the only
thing holding the answers.

**Nine calls were quarantined rather than fixed** — all nine are now closed in
§6t, and the `KNOWN_BROKEN` table they lived in is empty. They are recorded here
because the shape is worth recognising again: made with the role shown, refused
for a reason that is not a wrong role rule.

- **Six are the gym reaching into `/api/coaches/{id}/…`** — its Sessions tab
  retimes and cancels an affiliated coach's slots, sets their working hours,
  reads their pending cash; its Packages tab lists their package clients; and
  `GET /api/bookings/coach/{coachProfileId}` carries a coach id too.
  `OwnershipGuard.ownsCoachProfile` compares identities and knows nothing about
  affiliation, so all six are a **404 before any role rule is consulted** —
  widening `RolePolicy` would change the status code and fix nothing.
  The two layers disagree: `bookingVisibleTo` admits the manager because "the
  gym settles cash and assigns coaches for its affiliated staff", and
  `ownsCoachProfile` does not. Resolving that is a decision about the ownership
  model, which is why it is recorded rather than taken.
- **`PATCH /api/packages/*/deactivate` from the gym's Packages screen** is the
  opposite case — `coachPackageOwnedBy` refuses it *deliberately*: "a package is
  the coach's own product, the gym takes a cut of it but does not edit it". The
  button contradicts a decision already made.
- **`POST /api/coaches/*/inquiries` from the coach's ClientDetail** and
  **`PATCH /api/inquiries/*/respond` from the client's Inquiries** are a matched
  pair: both screens implement coach→client outreach, and the backend models
  client→coach (`send` calls `requireOwnClientProfile`; `inquiryAnswerableBy`
  admits the coach). One direction is wrong and it is a product question, not an
  authorisation one.
- **`POST /api/disputes` from the coach's MyBookings** raises a dispute whose
  `raisedBy` is the coach — and `DisputeServiceImpl.raise` calls
  `incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser())`, so a coach
  reporting their own session increments their own suspension counter.

**Eleven more are excused as role-conditional**, in the extractor's
`CONDITIONAL` table with a reason each: reachability says a screen *can* reach a
module, not that it does, so `AuthContext`'s `switch (user.role)` branches,
`PenaltyPay`'s `payer` prop and `disputesApi.raise`'s four id branches all get
attributed to roles that never take them. Over-approximating is the safe
direction here — a false alarm costs a triage, a missed call ships a 403.

**What this does not prove.** Role, not ownership; source, not a browser. The
first is why the six above exist and the second is why the
`fitlink.security.role-guard=report` staging pass is still worth running: real
requests exercise ownership too, and see paths built outside `src/api/`.

---

### 6t. Closing the nine (2026-09-02)

§6s found nine calls it could see but not settle: made with the role shown,
refused a layer lower. All nine are closed. They were three different bugs
wearing the same symptom, and only one of them was in the authorisation code.

**Six were one missing relationship.** `OwnershipGuard.ownsCoachProfile`
compares identities, which is right for a coach's own data and wrong for the
routes their *employing gym* runs. The rest of the codebase already disagreed
with it — `bookingVisibleTo` admits the manager because "the gym settles cash
and assigns coaches for its affiliated staff", and
`POST /api/gyms/{gymId}/coaches/{coachProfileId}/packages` exists for no reason
other than a gym placing a package for an affiliated coach. Six screens sat on
that disagreement answering 404.

The seam is `AFFILIATED_GYM_COACH_ROUTES` — an allowlist beside
`PUBLIC_COACH_READS`, because this is still the coach's data and something new
under `/api/coaches/{id}/…` should be theirs until someone decides otherwise:

| | |
|---|---|
| the gym gets | `availability`, `working-hours`, `session-payments`, `package-clients`, `packages`, and `GET /api/bookings/coach/*` |
| the coach keeps | earnings, templates, plans, certifications, portfolio, pricing, the profile — everything else |

Both halves of `affiliatedGymOperates` are load-bearing: without the route test
a gym would get every endpoint under an affiliated coach, earnings included;
without the affiliation test every gym would get every coach. `RolePolicy` was
widened to `COACH_OR_GYM` on exactly those routes, and three queries
(`availabilitySlotOwnedBy`, `coachPackageOwnedBy`, and the new
`coachAffiliatedWithManager`) now admit the manager.

> A seventh call of the same shape turned up while fixing these:
> `POST /api/gyms/*/coaches/*/packages` carries a `coachProfileId` too, so the
> gym's package-create form was 404ing as well. §6s could not see it — that
> test checks role, and the role rule for it was always right. It is fixed by
> the same seam.

**One was a stale comment beating a live endpoint.** `coachPackageOwnedBy` said
a package is "the coach's own product — the gym takes a cut of it but does not
edit it", while the endpoint two files over let a gym create one. A gym that can
create a package and never retire it is the worse of the two readings, so the
query widened and the comment now says why. **This is the one judgement call in
§6t**; the other eight follow from something the code already asserted.

**Two were an inquiry pointing the wrong way.** `CoachInquiry` is documented as
"a coach reaching out to a prospective client (mirrors GymInvitation, but coach
→ client)", the service notifies the *client* to "open Inquiries and reply", and
the client is who can block them. The guards had it backwards: the route rule
admitted a client to `POST /api/coaches/*/inquiries`, `requireOwnClientProfile`
pinned the *recipient* to the session, and `inquiryAnswerableBy` let the sender
answer their own message. The result was another endpoint reachable by nobody —
a client passed the route rule and was refused by `ownsCoachProfile`, a coach
never passed the route rule. Send now pins the sender, the client answers, and
**both frontend screens were already correct and needed no change**, which is
the clearest evidence of which side had it wrong.

**One was a button that should not exist.** The coach's MyBookings offered
"report a problem", which raises a dispute — and `DisputeServiceImpl.raise`
calls `incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser())`. A
coach reporting their own session moved themselves toward auto-suspension.
Removed; the client's dispute is still shown to the coach, raising one is the
buyer's.

**Tests.** The three layers are pinned separately because each can fail alone:

- `RoleGuardTest.AffiliatedCoaches` / `.Inquiries` — the role half.
- `OwnershipGuardAffiliatedGymTest` — that the guard asks the right question on
  the right routes, and refuses another gym's coach, a client and a second
  coach. Stubbed answers; it proves the routing, not the SQL.
- `OwnershipRelationshipIT` — the four queries in front of Postgres, each asked
  once about a party it must admit and once about a party it must not. This is
  the one that matters: a join silently returning zero for every affiliated pair
  would leave the mocked test green and all six screens dead.

Reverting any one layer fails its own tests; checked for each.

**What is still not proven.** The same thing §6s could not prove, minus these
nine: no test walks the frontend's calls through `OwnershipGuard` the way
`FrontendCallSurfaceTest` walks them through `RolePolicy`. Ownership needs a
database and a relationship, so the equivalent has to live in the integration
suite. Finding these nine took reading each one by hand.

### 6u. Phase 1 of the audit fixes (2026-09-02) — §0.2a 1, 3 and 5

The three defects an ordinary authenticated client could exploit. Chosen as one
batch because they are all small and all local; the remaining eight are either
a design decision (§0.2a 2), mechanical breadth (6, 7) or a programme (10, 11).

**Migration: `phase_ap_promo_redemption_limits.sql`**, applied to `deeebb` and
`fitlink_it` and folded into the baseline. Two columns, two CHECK constraints,
two indexes. No table.

#### The booking price is now the server's

`CreateBookingRequest.price` was written straight onto the booking and charged.
It is now an **estimate that is checked and never charged**:
`BookingServiceImpl` resolves the real figure through `SessionPricingResolver`
from the slot's own coach and `deliveryMode`, and refuses the booking if the
request disagrees.

Three details worth keeping:

- **Resolved from the slot's delivery mode, not the requested session type.**
  Those two are separately validated against each other later in the method, but
  taking the price off the slot means they cannot disagree in the first place.
- **The same resolver already backs the price the client is shown**
  (`AvailabilityServiceImpl`) and the gap charged on a reschedule
  (`RescheduleServiceImpl.priceDifference`). Three callers, one source, agreeing
  by construction rather than by discipline.
- **An unpriced coach now fails loudly.** `resolve` returning null throws rather
  than defaulting to zero. This should be unreachable — slot creation refuses to
  publish a slot in a mode the coach has not priced — but "should be
  unreachable" and "becomes free if it happens" is how the original bug read.

A mismatch answers *"the price of this session has changed, please refresh"*,
which is also what catches the frontend's `price: price ?? 0` when its own
lookup fails. That path used to book the session free with the coach paid
nothing, and needed no attacker at all.

**No frontend change was needed.** The UI already sends the price it looked up,
so the honest path still matches; the request shape did not change, so the
call-surface snapshot (§6s) is untouched and the §0.1 push-order rule does not
apply to this commit.

#### Credit cannot be spent twice

`createBooking` now loads the client with `findByIdForUpdate` instead of
`findById`. One line, and the repository method already existed —
`ClientMembershipServiceImpl` has used it against this exact shape since §6n.

**Lock order is now load-bearing: client → slot.** Nothing may reverse it.
`RescheduleServiceImpl` locks a slot and never a client, so the order is
consistent today, and a future path that takes both in the other order
deadlocks against booking. It is commented at the call site.

#### Promo codes cannot be redeemed past their limit

`redeem` now re-reads the promo code under `findByIdForUpdate` **before**
counting anything, and `checkEligible` enforces three caps: `singleUse`, a new
`maxRedemptions` (total) and a new `maxPerClient`.

Two decisions in here worth knowing about:

- **A row lock, not a unique index.** An index can only say "at most 1", and
  the caps are "at most N". Locking the code row is the same move
  `EarningsCreditService.movePlatform` already makes on the platform balance.
- **The lock is taken by `redeem` and deliberately not by `validate`.**
  `validate` is an advisory "would this work?" for the UI; taking a write lock
  to answer it would let any client serialise everyone else's redemptions of a
  popular code. The window that leaves is harmless — validate can say yes and
  redeem then say no, which is what happens anyway when somebody else redeems
  the last use a moment later.

**Behaviour change, deliberate:** `max_per_client` defaults to **1**, so a code
that was previously repeatable by one client forever is now once each. That
seemed the right default for something called a promo code, and it closes the
hole by default rather than on request. NULL still means unlimited. If that is
wrong for the business it is one line in `phase_ap`.

> A false start worth recording: `max_per_client` was first written `NOT NULL
> DEFAULT 1`, which contradicts the entity's "null means unlimited" *and* the
> CHECK constraint written beside it (`IS NULL OR > 0`). A NOT NULL column has
> no way to say "unlimited". The test caught it; the column is nullable.

#### Nine new integration tests, and all nine were made to fail first

`BookingPriceIT` (5) and `PromoRedemptionConcurrencyIT` (4). Integration rather
than unit because two of the three fixes *are* database primitives — a
`PESSIMISTIC_WRITE` read is not something a mock can have an opinion about.

These are also the **first tests of any kind** for booking creation and for the
`promo` package, both of which were on §0.2a 10's list of untested packages.
That list is why two of these three defects existed.

Each fix was reverted in turn and the suite re-run, per the rule in
`IntegrationTestBase` that a test which cannot fail is worth nothing:

| Revert | What failed, and how |
|---|---|
| trust `request.price()` again | 4 of the 5 price tests; the 1 EGP booking went through |
| `findByIdForUpdate` → `findById` for the client | `creditCannotBeSpentTwice` — **2 bookings paid from one balance** |
| drop the promo code lock | both race tests — **2 redemptions of a single-use code** |

#### What this broke on the way, and why it was the fixture's fault

Making the price server-derived broke three existing integration tests, which
is the useful part of the story. `BookingSlotConcurrencyIT` and
`CardMoneyBeforeSeatIT` built a coach with **no pricing row at all** and passed
a price in the request — a state production cannot reach, since slot creation
refuses to publish a slot in an unpriced mode. The fixture was modelling
something impossible, and only the request-body price had been hiding it.

`Fixtures.coach()` now prices the coach it creates (`DEFAULT_SESSION_PRICE`),
and the two tests send no price estimate, because neither has an opinion about
money. Worth remembering when writing the next booking test: **a fixture coach
must be priced, or every booking through it fails.**

**Tests at the end of this phase: 340 unit + 41 integration, 0 failures.**
Nothing else changed.


### 6v. Phase 2 of the audit fixes (2026-09-02) — §0.2a 2 and 4

The balance ledger. No migration: this is entirely about how the existing
columns are written.

**First, an upgrade to what §0.2a claimed.** Finding 2 was *read and traced*.
It is now *reproduced*: `BalanceLostUpdateIT` releases two held payments for one
coach at once against the unfixed code and the coach ends on **200.00 where
400.00 was owed**. Half the money, gone, with no error anywhere. The gym case is
the same. Nothing in the previous suite could see it — the escrow tests race
eight releases of *one* payment and are saved by a conditional UPDATE on the
**payment row**, and two different payments never contend for that row.

#### Two shapes, two primitives

The twenty-odd mutation sites are not all the same problem, and using one answer
for both would have been wrong:

| Shape | Example | Primitive |
|---|---|---|
| **Plain delta** — new value does not depend on the old | credit a coach their share | `UPDATE … SET credit_balance = credit_balance + :delta` |
| **Check-then-act** — new value is computed *from* the old | "pay out everything", "clear what is owed" | `findByIdForUpdate` row lock |

A delta cannot express "set it to zero and tell me what it was", and a lock is
heavier than a delta needs. The split is the design.

**All delta movement now goes through one place.** `EarningsCreditService` grew
`moveCoach` / `moveGym` / `moveClient`, and `penalty`, `appeal`, `schedule`,
`reschedule`, `dispute`, `suspension` and `booking` call those instead of each
writing `setCreditBalance(getCreditBalance().add(…))` for themselves. The client
side is in there too — a client's balance is not an "earning", but it is the
same column with the same race, and a second primitive would have drifted.

> **The `refresh` is not decoration.** A bulk update leaves the entity holding
> the old figure, and nothing in this application is `@DynamicUpdate` — so a
> later flush that dirties that entity on *any* field writes every column,
> including the stale balance, straight back over the update. Refreshing inside
> the primitive means no caller can reintroduce the bug from a distance. This is
> the same family as the §4 detached-entity trap.

**Six methods take a lock instead**: `payOff`, `payOffCoach`, `payOffGym`,
`redeemCoachCredit`, `redeemGymCredit`, `redeemClientCredit`. `redeemPaysOutOnce`
shows why — unlocked, two concurrent cash-outs each pay out the **whole**
balance. The lock must be the first touch of the row in the transaction, because
a `FOR UPDATE` on a row the persistence context already holds takes the lock and
hands back the cached copy; the repository javadoc says so at each one.

#### Loyalty (§0.2a 4)

Same two shapes. Awards are deltas (`addToLoyaltyPoints`); `LoyaltyPerkServiceImpl.redeem`
is check-then-act and takes two locks — the perk, for its `redemptionLimit`, and
the client, for their points. `awardForGymEntry` also picked up the
`@Transactional` its four siblings had, which was latent rather than broken: its
one caller is transactional, but `award` reads a lazy association, so the first
caller to reach it outside a transaction would have got a
`LazyInitializationException`.

#### A test that did not prove what it looked like it proved

Worth recording, because it nearly went in as-is.

`pointsCannotBeSpentTwice` races two redemptions of **one** perk by a client with
exactly one perk's worth of points, and passes. It looks like it proves the
client lock. **It does not** — both redemptions contend for the same *perk* row,
so the perk lock serialises them and the test stays green with the client lock
removed entirely. That was found by reverting, not by reading.

The case that earns the client lock is one client redeeming **two different**
perks at once: two perk rows, two locks, nothing serialising them but the
client's own row. `pointsCannotBeSpentAcrossTwoPerks` is that test, and without
the client lock it hands out two perks for one perk's worth of points and leaves
the client on **-100**.

The general lesson, and it applies to the rest of §0.2a: *a concurrency test
passing tells you the scenario is safe, not that the guard you just added is the
thing making it safe.* Revert the specific guard, not just any guard.

#### Verification

Every fix reverted in turn:

| Revert | What failed |
|---|---|
| `moveCoach`/`moveGym` back to read-modify-write | `twoPaymentsOneCoach`, `twoCreditsOneGym` — **200.00 of 400.00** |
| `lockCoach` → `findCoach` in `redeemCoachCredit` | `redeemPaysOutOnce` — **two full payouts** |
| client lock in `LoyaltyPerkServiceImpl.redeem` | `pointsCannotBeSpentAcrossTwoPerks` — **two perks, one perk's points** |
| `addToLoyaltyPoints` back to read-modify-write | `twoAwardsOneClient` — **5 points where 10 were earned** |

`PenaltyLedgerTest` needed rewriting rather than restubbing. It asserted the
transfer invariant by reading the two entity balances, and the arithmetic has
moved into a collaborator — so it now asserts the equal-and-opposite
*movements*, which is what that layer is actually responsible for, and the
arithmetic itself is asserted against a real database in `BalanceLostUpdateIT`.
One trap in doing that: `eq(new BigDecimal("-100.00"))` does not match
`-100.0000`, because `BigDecimal.equals` is scale-sensitive. Compare captured
values with `isEqualByComparingTo`.

**Tests: 340 unit + 48 integration, 0 failures.**

#### What is still open in this area

Every remaining `setCreditBalance` in the codebase is one of the six locked
check-then-act methods, the platform account (already locked), the booking credit
spend (locked in §6u) or the perk redemption (locked here) — checked by grep, and
worth re-running that grep after any change here.

The eventual destination is still an append-only ledger table where the balance
is a sum rather than a column (§0.2a 2 listed it as option (c)). That would also
give the audit trail in §0.2.7 somewhere to live. Not needed now, and a much
bigger change than this one.


### 6w. Phase 3 of the audit fixes (2026-09-02) — §0.2a 8 and 9

The two scheduler defects. No migration, and — the surprise of this phase — no
Redis.

#### 9: one bad booking no longer stalls the sweep

`BookingAutoCompletionScheduler` called `completeBooking` in a bare loop. One
booking that threw aborted the run, and because the sweep re-selects the same
overdue rows every five minutes it aborted at the same row on every subsequent
run — auto-completion stopped for **every** booking behind it, permanently, and
the only symptom was a stack trace on a timer.

Five lines of try/catch, copied from `ClassAttendanceAutoCompletionScheduler`,
which has had exactly this guard and exactly this comment since it was written.
The lesson had been learned once and applied to one of the two files.

#### 8: one instance runs each job

`SchedulerLock` wraps each of the eight `@Scheduled` methods in a Postgres
advisory lock keyed on the job's name. A second instance is turned away and
does nothing, which is the correct outcome — the instance holding the lock is
already doing this run's work, and the next tick is minutes away.

**§0.2a expected this to wait for the Redis decision in §0.2.5. It did not need
to,** and the reason is worth keeping, because it also says why the rate limiter
still does need Redis:

> Scheduling needs shared **exclusion** — "is anyone else running this?" — and
> Postgres gives that away in one function call. Rate limiting needs shared
> **counters**, which Postgres does not give away and Redis does. They looked
> like one problem because both are "per-instance state that should be shared".
> They are not.

Three decisions inside it, each with a trap behind it:

- **An advisory lock, not a `scheduler_locks` lease table.** The usual answer
  (ShedLock's) needs a `locked_until` lease so a crashed holder does not block
  the job forever. Postgres gives that away too: a **session** advisory lock is
  released when the connection ends, however it ends. A killed instance drops
  its TCP connection and the lock goes with it. No lease to tune, no clock to
  trust, no table to migrate.

- **A connection held explicitly for the job's duration.** A session advisory
  lock lives on one connection, and a pooled `JdbcTemplate` promises nothing
  about using the same one twice — so lock and unlock would land on different
  connections and the unlock would silently do nothing.

- **Not `pg_try_advisory_xact_lock`.** The transaction-scoped variant releases
  itself and needs no held connection, which is tempting. It would also force
  the whole job to run inside one transaction, and that would quietly destroy
  the per-item transactions the two auto-completion sweeps depend on — the same
  property finding 9 above is about. Holding a connection is cheaper than
  breaking that.

- **CRC32 for the key, not `String.hashCode()`.** The key has to mean the same
  thing in every process, and `hashCode` is only contractually stable within one
  JVM run. Two instances disagreeing about the key for one job would each take a
  different lock and both run it — the exact failure this class prevents, and it
  would look like the class simply not working.

#### Verification

Six new tests: four in `SchedulerLockIT`, two in
`BookingAutoCompletionSchedulerTest`. The lock ones are integration tests
because the mechanism *is* `pg_try_advisory_lock` and a mock cannot have an
opinion about whether it excludes anybody; the stall one is a unit test because
what it checks is control flow, and a mock that throws on demand states that
better than a real failure that is hard to stage.

Two of the lock tests are about the failure mode that is *worse* than the bug:
a lock that is never released runs the job once and then never again, and the
first run looks perfectly fine. So one test runs the job twice in a row, and
one throws from inside the job and then checks the lock is still takeable.

| Revert | What failed |
|---|---|
| drop the try/catch | `oneFailureDoesNotStrandTheRest` — the exception escapes and bookings 2 and 3 are never reached |
| `tryLock` returns true unconditionally | `secondCallerIsTurnedAway` — the job body runs twice |

> A process note: the first attempt at that second revert used a shell one-liner
> whose `&&` was mangled by escaping, so the edit never applied and the test
> "passed" against unmodified code. A revert check that silently does not revert
> is worse than no revert check, because it manufactures confidence. Check that
> the edit landed before trusting the run — `grep` for the marker.

**Tests: 342 unit + 52 integration, 0 failures.**


### 6x. Phase 4 of the audit fixes (2026-09-02) — §0.2a 6 and 7

Input validation and what each failure answers. One fix seen from two sides, so
they were done together. No migration.

#### The line between 400 and 409

Forty conditions meaning "your request is malformed" answered **409**, which
says the opposite: the request was fine and the world was not. A caller could
not tell "you sent nothing" from "that slot is already taken", so nothing could
decide whether retrying unchanged had any hope.

`BadRequestException` → 400 now exists, and the rule for which is which is
stated in its javadoc and enforced by choosing carefully rather than by pattern:

| | |
|---|---|
| **400** | decided by the request body **alone** — it can never succeed as written |
| **409** | needs stored state to know — it would have succeeded a moment ago |

That rule is why *"stars must be between 1 and 5"* became a 400 while *"reversal
amount must be between 0 and the amount still owed"* stayed a 409: the second
one's bound comes from the database. Same for *"only a waiting entry can be
left"* and *"gender must be set to compute BMR"* — both read stored state, both
stayed. **Forty converted, five deliberately not.**

#### Validation that actually runs

`@Valid` on all **110** request bodies, and constraints on the DTOs behind the
money and identity paths — booking, package, membership, payment, promo,
rating, health, loyalty, specialty. `spring-boot-starter-validation` was already
a declared dependency; it had simply never been used.

Most constraints **mirror a check the service already made**, so they change no
behaviour — they move the rejection earlier, state it once instead of three
times, and make it consistent. The service checks stay as defence in depth.

Two are genuinely new and deliberate:

- **`weightKg` and `heightCm` are now bounded** (20–500kg, 50–270cm). The
  service required them to be *present* and never checked they were *plausible*,
  so a negative weight computed and stored a nonsense BMR. The bounds are wide
  on purpose: they exclude nonsense, not unusual people.
- **`discountValue` must be positive.** A negative discount is a surcharge.

**Not yet constrained:** roughly eighty further request DTOs carry `@Valid` but
no annotations, which is a harmless no-op. Adding them is additive and can
happen in batches; the plumbing that makes them mean anything is what landed
here.

#### Two bugs found by writing the tests

Neither was on the audit list; both are the same shape as things already fixed.

- **A rate limiter answering 409.** `FitnessConnectionController.limit` threw
  `ConflictException` for "too many attempts". `TooManyRequestsException`
  already existed and `GlobalExceptionHandler` already mapped it — with a
  comment saying a limiter's refusal must never be mistaken for the failure it
  was protecting against. This was the one caller not using it, so a client
  backing off on 429 saw a 409 and had no reason to wait.

- **The right path with the wrong verb returned 500.** A draft test posted to a
  GET-only path and got a server error. Spring raises
  `HttpRequestMethodNotSupportedException`, nothing handled it, and the
  catch-all reported the caller's mistake as a server fault while logging a
  stack trace per hit. This is *identical* to the `NoResourceFoundException`
  case fixed earlier for unmapped URLs — that one was fixed and this one was
  left, because nothing had ever tried the wrong verb on a real path. Now 405.

`HttpMessageNotReadableException` got the same treatment: malformed JSON was a
500 and is now a 400.

#### Ownership runs before validation, and that is the right way round

Worth knowing before writing the next test here. A draft expected a 400 on the
body of a request naming a booking that did not exist, and got a **404** —
`OwnershipGuard` answers before the controller's parameters are bound. That
ordering is correct: a caller who cannot see a resource should not be able to
probe its request schema. A test that wants to reach the validator needs a
resource the caller actually owns.

#### Verification

Nine new tests. `ErrorStatusContractTest` (6 unit) pins what each failure
answers. `RequestValidationIT` (5) proves it over real HTTP — necessary,
because a handler unit test cannot show that `@Valid` is wired, that the
validator is on the classpath, or that Spring raises before the controller
body runs. Adding `@Valid` to 110 parameters and never checking one over the
wire is exactly how the starter came to be a dependency nothing used.

**Verified able to fail:** removing `@Valid` from `createBooking` makes
`missingRequiredFieldIs400` return **404** — the null slot id travels all the
way to "slot not found". That is the old behaviour, and a fair summary of why
it was worth changing: the caller was told the slot did not exist when what
they had actually done was fail to name one.

**Tests: 349 unit + 57 integration, 0 failures.**


### 6y. Phase 5 (2026-09-02) — §0.2a 10 and 11, dented rather than closed

These two are programmes of work, not defects with a fix, and it would be
dishonest to tick them the way §6u–§6x are ticked. What follows is what
actually changed and what did not.

#### 11: the endpoints that grow forever are now bounded

`PageParams` gives a list endpoint an optional `page`/`size` with a default of
200 and a hard maximum of 500. Applied to the three that grow **monotonically
for the life of an account**: a user's notifications, a client's booking
history, a coach's booking history.

Two decisions worth keeping:

- **The bound applies by default, not on opt-in.** This is the whole point.
  Optional paging that every existing caller ignores bounds nothing at all, and
  the endpoint stays exactly as unbounded as it was — with the ticket closed.
  `PageParamsTest.boundApppliesWithoutTheCallerAskingForIt` is the test that
  exists to say so.
- **The response is still a plain array.** Same path, same method, same shape —
  so no frontend change, and the call surface (§6s) is untouched. The trade is
  that a caller wanting the 201st notification must ask for page 1; all three
  are ordered newest-first, so the default window is the part anyone looks at.

An absurd `size` is refused with 400 rather than quietly replaced with a
default, which is why this is not `@PageableDefault`: a caller asking for a
million rows has made a mistake and should be told (§6x's distinction).

**Not done, and deliberately:** the other ~104 list endpoints. Most are bounded
by the world — a gym's classes this week, a coach's open slots, whatever is
currently pending — and paginating them would add ceremony without removing
risk. The ones worth doing next, when data justifies it, are ratings per coach
or gym and penalty charges per party: they grow, but far more slowly than a
notification feed.

#### 10: the first tests of any business logic, and the honest score

| | Before the audit | Now |
|---|---|---|
| Test classes | 38 | 49 |
| Packages with any test | 10 of 33 | 14 of 33 |
| Business logic covered | none | booking creation, promo, loyalty, pricing, ratings, validation, scheduling |

The 38 classes this file complained about were **all** auth, money, QR or
concurrency. There are now tests for things a user does. Two new ones were
picked deliberately rather than for coverage:

- **`SessionPricingResolverTest`.** This class had no tests, which mattered
  more after §6u than before it: a booking's price used to arrive in the request
  body and now comes from here. Its gym fallback is the interesting part — an
  affiliated coach does not set their own price, and without the fallback they
  are unbookable with nothing in the UI to explain why.
- **`RatingAggregateServiceTest`.** It decides the number on a coach's profile
  and whether they get the 4.8 badge. Two properties are pinned that are not
  obvious from reading it: sessions and packages are **one pool** rather than a
  mean of two means (three package ratings must not outweigh thirty session
  ratings), and the badge boundary is **inclusive** — the coach sitting exactly
  on 4.8 is the one who will notice.

**Still untested, and this is the honest list:** `nutrition` (45 files, still
the largest package in the application), `workout`, `gym`, `pkg`, `schedule`,
`membership`, `reporting`, `admin`, `health`, `promo`, `reschedule`,
`workinghours`, `specialty`, `invitation`, `inquiry`, `classissue`,
`certification`, `referral`, `portfolio`, `appeal`, `platform`.

Nothing tests that a diet plan can be written, a class scheduled, or a package
bought. **Finding 10 stays open** and should stay open until that sentence is
false. What has changed is that it is no longer true that *nothing* about the
product is tested, and the two defects §6u found in `promo` and `loyalty` are
the standing argument for why the rest of the list matters.

**Tests at the end of §6y: 371 unit + 57 integration, 0 failures.**

---

### 6z. The second sweep fixed (2026-09-03) — §0.2b A, B and C

Three findings, done in the order §0.2b asked for: A because it is
deployment-blocking, C because it is one line and makes B's benefit visible, B
because it is the largest diff and the least urgent. They touch different
files and did not conflict.

**Tests: 376 unit + 58 integration, 0 failures** — five unit tests and one
integration test more than §6y left. Each was made to fail first, and the
numbers below are from those runs rather than from reasoning.

#### A. The timezone is now stated, and a deployment that disagrees will not start

Nothing anywhere named a zone. 150 `LocalDateTime.now()` calls and 105
`timestamp without time zone` columns meant "local time in whatever zone the JVM
happened to have", and that is correct right up to the moment the JVM's zone
changes — which is exactly what deploying to a UTC host does, silently, to every
penalty window, reminder, auto-completion cutoff, QR expiry and cash-confirm
window at once.

Two properties and one check:

```properties
# application.properties
fitlink.time-zone=${FITLINK_TIME_ZONE:Africa/Cairo}
spring.jackson.time-zone=${fitlink.time-zone}
```

`Africa/Cairo` is the default because every row already in `deeebb` was written
in it. Changing that value does not move the data, it reinterprets it — there is
no column that would tell you it happened.

`ProductionSafetyCheck` gained a fourth kind of question. The other five ask "is
this switch safe"; this one asks "does the deployment agree with itself", and
reports three separable disagreements: the zone is unstated, the JVM is in a
different one than the configuration says, or the JVM and Jackson are in
different ones. It compares `ZoneId.systemDefault()` against configuration
rather than hard-coding Cairo, so a second city is a configuration change.

`verify` gained a two-argument form taking the host zone, and the tests call
that. A check whose result depends on whose laptop runs it is not a check —
before this, `ProductionSafetyCheckTest` would have passed in Cairo and failed
in a UTC CI runner.

**Verified by booting, not by reasoning.** Under the `prod` profile with every
other required setting supplied:

| | |
|---|---|
| `TZ=UTC` | refuses, and the timezone is the *only* problem it lists: *"the JVM's default zone is 'UTC' but fitlink.time-zone says this deployment runs in 'Africa/Cairo' … would be answered about 3 hour(s) out. Set TZ=Africa/Cairo"* |
| `TZ=Africa/Cairo` | `Started FitlinkApplication in 7.028 seconds`, against the real `deeebb` |

Made to fail first: commenting out the one `verifyTimeZone` call fails 4 of the
5 new tests (the fifth is the positive "a second city is accepted" case, which
correctly passes either way).

**What this does not fix, said plainly.** Egypt observes DST again, so one local
hour a year does not exist and one happens twice, and a slot in that hour is
still ambiguous. Pinning makes the system *specified*, not *timezone-correct*.
The real answer is `timestamptz` and `Instant` for everything compared against
`now()` — a migration across 105 columns, worth doing deliberately if this ever
serves a second city, not worth drifting into. **The deployment consequence:
`TZ` is now a required environment variable. An instance without it does not
start.**

#### C. The N+1, and the number that says it is gone

One line:

```properties
spring.jpa.properties.hibernate.default_batch_fetch_size=50
```

`BookingServiceImpl.toResponse` turned out to walk **seven** lazy associations
per row, not the four §0.2b counted: client, that client's user, coach, the
coach's affiliated gym, the availability slot, the client package and the client
membership.

`ListQueryCountIT` measures it against a real Postgres, and asserts the property
rather than a number: **the query count must not grow with the row count.** Not
"a list costs at most K queries" — K depends on how many associations the mapper
touches today, so that test fails whenever somebody adds a field, which teaches
people to raise the number instead of looking at it.

| | 5 bookings | 20 bookings |
|---|---|---|
| before | 17 queries | 62 queries |
| after | 5 queries | 5 queries |

Three queries per row before; flat after. Extrapolated to §6y's page cap of 200,
that is roughly 600 queries a request becoming a handful. Every row is a
different client, so the client and user associations are genuinely distinct and
cannot pass by first-level cache hits.

Made to fail first: commenting the property out fails the test with the numbers
above.

`@EntityGraph` on specific queries is still the exact fix and is still available
for any endpoint that is slow *with* this on — but it is per-query work forever,
whereas this fixed every list in the application at once.

#### B. 82 foreign keys, 82 indexes

`phase_aq_foreign_key_indexes.sql`. Generated from `pg_constraint` rather than
typed — 82 hand-written index names would be wrong somewhere — with the
generating query kept in the file's header so the next person can re-derive it.
No generated name collided with an existing index; checked before writing.

Applied to `deeebb` and `fitlink_it`. Both now answer **0** to §0.2b B's
counting query and still hold 80 tables.

**The `EXPLAIN` in §0.2b B could not be reproduced as written, and this is worth
knowing.** `coach_ratings` holds four rows in `deeebb`, and on a four-row table
Postgres correctly prefers a sequential scan whether the index exists or not —
so re-running that query after the migration still shows `Seq Scan`, and would
have read as "the fix did nothing". The measurement was rebuilt at a size where
the plan is a real decision: a throwaway database restored from the baseline,
100,000 ratings across 500 coaches, `ANALYZE`, then the same query.

| | plan | buffers | time |
|---|---|---|---|
| before | `Seq Scan`, 99,800 rows removed by filter | 1,137 | 6.287 ms |
| after | `Bitmap Index Scan on idx_coach_ratings_coach_profile_id` | 205 | 0.283 ms |

Roughly 22× faster and 5.5× fewer buffers, on one of the 93 queries in
`src/main/java` that filter on one of these columns.

Plain `CREATE INDEX`, not `CONCURRENTLY`: nothing is deployed and every table is
small, so the brief lock costs nothing and the file stays runnable inside one
transaction. Against a database with real traffic, convert them — `CONCURRENTLY`
cannot run in a transaction block, so that version is 82 separate statements
with no `BEGIN`.

**The baseline was hand-patched, not re-dumped**, for the reason §6u learned: a
fresh `pg_dump` from Postgres 18 rewrites several hundred lines of
CHECK-constraint spelling and buries the real change. The 82 statements were
appended in the dump's own idiom, following the convention the `phase_an` and
`phase_ao` blocks already established at the end of that file. Re-verified the
way §2 asks — restored into an empty database and diffed against the phase-built
`fitlink_it`: 277 indexes and 702 columns on both, lists identical, 80 tables,
0 unindexed foreign keys.

#### What the three of them together were

§0.2b's closing note was right: an unindexed foreign key made each of the N+1's
per-row queries a sequential scan, on an endpoint that used to return every row.
Each alone was survivable. The three fixes are one line, one line and one
generated migration, and none of them changed a single line of application
logic.

---

### 6aa. The third sweep fixed (2026-09-03) — §0.2c 3, 1 and 2

Done in the order §0.2c ended with: **3** first because it was ten lines and
somebody had already written the hard part, then **1** because it is the only
one of the three a user can see, then **2**.

**Tests: 386 unit + 61 integration, 0 failures** — ten unit tests and three
integration tests more than §6z left. Each was made to fail first, by the
mutation named in its own javadoc.

#### 3. The sweeper that existed and was never called

`OAuthStateRepository.deleteExpiredBefore` was written, correct, and dead.
`OAuthStateSweeper` is what was missing: a `@Scheduled` every six hours, inside
`SchedulerLock` like every other job since §6w.

**The one decision worth recording is the retention window.** The obvious
implementation — delete everything past `expiresAt` — would be wrong.
`OAuthStateService.consume` looks a state up by hash *without* filtering on
`expiresAt` or `usedAt`, deliberately, so it can tell an expired state from a
replayed one from a fabricated one; those are three different answers when
somebody reports a connect that failed. Purging at the boundary turns every
timed-out connect into "that state never existed" — the less useful answer and
the more alarming one. So expired states are kept 24 hours first. The credential
is dead either way; the retention is for the diagnostic, not the state.

`OAuthStatePurgeIT` pins that: the interesting assertion is the one that says a
state which expired eleven minutes ago is **still there**.

#### 1. My Runs — Strava reaches a user for the first time

§0.2c 1 said the Strava integration had no UI. The gap was one layer deeper than
that: `ActivityFitnessProvider.fetchActivities` existed and documented itself as
"feeding the client's My Runs", and **nothing called it** — no service method, no
endpoint, no screen. Connect and disconnect were reachable; the runs were not.

What was added:

| Layer | |
|---|---|
| `FitnessDtos.ActivityResponse` | a DTO the controller owns, so the provider's internal shape cannot leak by default |
| `FitnessConnectionService.listActivities` | refreshes the token, calls the provider, sorts newest-first |
| `GET /api/fitness/{provider}/activities` | `?days=` clamped to [1, 365], rate-limited to 20 per 5 minutes |
| `src/components/MyRuns.tsx` | the section, inside My Progress |
| `client.runs.*` | 25 keys in English and Arabic |

**Nothing is stored.** There is no activities table and deliberately so: Strava
is the record of truth, an athlete can edit or delete a run there at any time,
and a local copy would start disagreeing with the app the user actually recorded
in — silently, and in the direction that makes this app look wrong. Storing them
would also mean holding fitness data at rest for a feature that only displays
it. The cost is a provider round trip per view, which is why the endpoint is
rate-limited harder than its neighbours: the quota being spent is the user's,
and they cannot see it happening.

**Three states are not "no runs"** — never connected, grant revoked, provider not
configured on this server — and an empty list expresses none of them. Each throws
a `ConflictException` with its own message, and `MyRuns` renders a different
prompt for each. `MyRunsActivityTest` pins all three; they are the assertions
worth having, not the happy path.

**The runs are not fetched until the connection is known.** `MyRuns` loads
`/connections` first and the runs section's `load` returns `null` until that says
there is something to fetch — `useSection` treats null as settled, not pending,
so the region renders its connect prompt instead of spinning. Otherwise every
client who has never used Strava would spend a provider request, on every visit
to My Progress, to be told something `/connections` already knew. Verified in the
browser: on a disconnected account the only call made is `/api/fitness/connections`.

**A bug found on the way.** The OAuth callback redirected to
`/client/connections` — a route the frontend has never had. It was written before
any UI existed, so a completed Strava connect would have landed on the app's
not-found page. It now returns to `/client/health`, where My Runs lives, and
`MyRuns` reads the `status` flag once, shows a toast, and strips it from the URL
so a refresh does not replay it.

**Where it lives, and why there.** Profile → My Progress, last section on the
page. Last because it is the only section that depends on an outside service: on
a deployment with no Strava credentials it renders nothing at all, and a section
that can vanish should not leave a hole in the middle of the page.

**Verified in the browser**, not only by tests: signed in as
`delivery-verify-client@example.test`, the section renders its empty state in
English and in Arabic with the layout mirrored, `/api/fitness/connections`
answers 200, `POST /api/fitness/STRAVA/connect` returns a real Strava consent URL
with a bound state, and the activities endpoint answers 409 *"Connect Strava to
see your runs."* rather than an empty list. The `backend-strava` entry in
`.claude/launch.json` is what made that possible — it boots with placeholder
Strava credentials so `isConfigured()` is true and the section renders; real keys
are still needed for an actual connect.

#### 2. A session now has an end, and dead ones are cleared

Two separate things, and it is worth keeping them apart because only one is a
security fix.

**The cap is the security half.** `authenticate` slid the 30-day expiry forward
on every request with nothing above it, so a token used at least once a month
never expired. A stolen token that is *being used* is exactly the token that kept
renewing itself. There is now
`fitlink.auth.session-absolute-ttl-days` (90), measured from `issuedAt` so
activity cannot postpone it, checked before the slide, and the slide is clamped
to it — an `expiresAt` past the cap would be a date the user reads on their own
device and that is not true.

> **Behaviour change:** every session ends 90 days after it was issued, however
> much it is used. Nobody is signed out today — the cap is longer than any
> session in `deeebb` — but it will start signing people out, and that is the
> intent.

**The sweep is housekeeping, and calling it a security fix would be wrong.**
`auth_sessions` had nothing that ever deleted a row. Those rows were never
*honoured* — `AuthSession.isLive` reads expiry off the clock, not a stored flag —
so removing them makes nothing safer; it stops the table growing for the life of
the deployment. §0.2.6 named two unbounded tables; this was the third, and the
only one whose rows are credentials, even spent ones. `AuthSessionSweeper` runs
daily and keeps dead sessions 30 days, because `revokedReason` is the only place
a suspension cascade writes itself down and it is the answer to "was I signed
out, or did something happen to my account".

**§0.2c 1's remaining half is now closed too** — see below.
#### The session screen, added after the rest (2026-09-03)

§6aa first shipped without this and said so. Closing it now, because the two
fixes above are both the *system* acting on its own clock and neither helps the
case the feature exists for: somebody who believes another person has their
password and needs the other sessions dead **now**, not in ninety days.

`ActiveSessions` sits on the client, coach and gym profile screens, between the
settings toggles and Sign Out — below the toggles so an ordinary visit does not
open with a security panel, above Sign Out because "where am I signed in" and
"sign me out" are one question.

Nothing was needed on the backend. `GET /api/auth/sessions` and
`POST /api/auth/logout-all` already existed, `/api/auth/**` is already `ANY`, and
`liveSessionsFor` was already there. The whole gap was a caller.

**Two decisions worth recording.**

*`logoutEverywhere` does not swallow its error, and `logout` does.* Ordinary
sign-out clears the device in front of you whatever the server said — worst case
is one stale row. This is somebody acting on a suspected compromise, and
clearing the local session while the revocation silently failed would show them
a login screen that means nothing: every other device still signed in, and no
way to know. So it awaits the call, lets the error reach the UI, and clears
local state only once the server has agreed.

*The device name is a crude string match, not a UA parser.* A parser is a
dependency and a maintenance burden for a string whose only job is helping
somebody recognise their own devices, and they are all wrong about something.
Anything unmatched falls through to "Unknown device" rather than a confident
mislabel — "Windows PC" on what was actually a phone is worse than admitting we
do not know. Order matters in the browser check: Edge and Opera both carry
"chrome", and Chrome carries "safari", so it goes most-specific first.

The IP is shown as *"Seen from …"* and never as a location. It is
client-influenced through `X-Forwarded-For` and the server records it without
deciding anything on it; rendering it as a place would invent a precision the
data does not have.

**Verified end to end in the browser**, and the verification found real evidence
for why the screen was needed: the test client had **three** live sessions —
this device, an earlier login from the My Runs verification, and one from
2026-09-02 with no user-agent at all — none of which anyone had been able to see
or end. Signing out of all devices returned the app to the welcome screen, and
signing back in showed **one** session. Also checked in Arabic, RTL, with the
date localised and the "only this device" copy correct once there was one.

**Admin is covered too, and a claim made here first was wrong.** This section
originally said the admin app had no sign-out anywhere. It does — bottom of
`pages/admin/Dashboard.tsx`, and it has all along. The sweep that "found" the
gap grepped `src/layouts/` and `src/components/` and a `pages/admin/Home.tsx`
that does not exist, and drew a conclusion from an absence it had not actually
looked for. The real gap was narrower and is now closed: `ActiveSessions` sits
above that Sign Out button, so an admin — the account most worth being able to
audit and cut off quickly — sees the same list as everyone else.

One rough edge, stated rather than hidden: the admin screens are English-only by
convention and hardcode their strings, while this component goes through `t()`.
Admins have no language toggle, so it only shows if an admin's browser has been
switched to Arabic on another account — one Arabic panel in an English screen.
Translated-but-inconsistent beats untranslated; worth knowing before someone
files it as a bug.

### 6ab. Two catalogue reads a signed-out visitor needs (2026-09-12)

**The defect.** `GET /api/specialties` and `GET /api/hero-slides` are called by
screens nobody is signed in on — the client and coach sign-up forms (specialty
picker) and the welcome screen (slideshow artwork). Both had an `ANY` rule in
RolePolicy, and neither was in SecurityConfig's public list, so
`anyRequest().authenticated()` answered every visitor **401**. Both screens were
written to degrade quietly: the picker renders only when the list is non-empty,
and the slideshow falls back to gradients. So new coaches could not choose
specialties at sign-up, and no visitor ever saw the uploaded artwork, and
nothing on screen said so. `HeroSlideController`'s own comment already called
its GET "deliberately unauthenticated-friendly"; the filter chain disagreed.

**Why nothing caught it.** RoleGuard and OwnershipGuard both pass anonymous
requests through, leaving "public or not" entirely to SecurityConfig, and
`FrontendCallSurfaceTest` skips `PUBLIC` rows for the same reason (line 104).
The snapshot's `PUBLIC` rows cannot simply be asserted reachable either — Welcome
and Login also list calls they only make once a session exists (`/api/auth/me`,
logout), so the extractor over-approximates there.

**The fix.** `SecurityConfig.PUBLIC_READS`, matched for **GET only** and on
**exact paths**. `PUT /api/hero-slides/{slot}`, `/api/admin/specialties/**`, and
every other catalogue read stay authenticated. What becomes visible without a
session: active specialties (`id`, `name`, `isActive`) and the four hero slots'
images — no field an account owns.

**Verification.**

| Check | Result |
|---|---|
| `PublicCatalogueIT` (new, 4 tests) — both reads 200 anonymously; PUT slide, POST on the public path, admin list, `/api/specialties/1`, session-types, session-count-options all 401 | pass |
| Able to fail: the `PUBLIC_READS` line commented out, only this IT run | exactly the two read tests fail, `expected: 200 but was: 401`; source restored byte-identical |
| Full suite, `./mvnw -Pit verify` | **386 unit + 65 integration, 0 failures** |
| Live probes on a restarted instance (8081) | 200 for the two reads; 401 for all seven edges above plus `/api/gyms/search` |
| Browser, signed out | coach and client sign-up render the specialty picker; welcome renders 4 of 4 hero images |

**Two more found on the way — both fixed the same day, owner-approved.**

*Coach sign-up could not search gyms.* `RegisterCoach` called
`GET /api/gyms/search` signed out — the same 401 — so the affiliated-gym search
stayed empty and the "where you trained" dropdown had no gyms; an affiliated
coach could only finish through "other gym" free text. Search was **not** opened:
`GymResponse` carries `approvalStatus`, `pendingRejectionReason`, address,
imagery and ratings. Instead there is a new narrow read,
**`GET /api/gyms/directory?search=`** → `GymDirectoryEntry(id, businessName,
city)`, backed by the same approved-only query as search (so it can never list a
gym search would not), public in `PUBLIC_READS`, `ANY` in RolePolicy for signed-in
callers. `RegisterCoach` uses `gymsApi.directory()`; `TrainingHistoryEditor`'s
`gyms` prop is now `Pick<GymResponse, 'id' | 'businessName'>[]` so both callers
fit. Signed-in screens keep `search()`.

*Any gym manager could replace the welcome artwork.* RolePolicy had
`PUT /api/hero-slides/*` as `GYM`; the slideshow is platform-wide and the only
screen that edits it is admin's. Now `ADMIN_ONLY`.

| Check | Result |
|---|---|
| `PublicCatalogueIT`, now 6 tests — adds: directory lists an approved gym and not a pending one, carries none of search's extra fields, honours `?search=`; `/api/gyms/search` and `/api/gyms/directory/1` stay 401 anonymously; hero PUT is 403 for a gym manager and 200 for an admin | pass |
| `RoleGuardTest` — `gymCannotReplaceHeroSlide` | pass |
| Able to fail: `PUBLIC_READS` line removed **and** the hero rule put back to `GYM`, only this IT run | exactly 4 fail — the three signed-out reads and `heroArtworkIsAdminOnly`; both files restored byte-identical |
| Full suite, at the time | **387 unit + 67 integration, 0 failures** — current totals are in §0.1 |
| Call surface regenerated | RegisterCoach's row is now `PUBLIC GET /api/gyms/directory`; see §0.0 for the extractor fix this needed |
| Live + browser for the directory and hero rule | done 2026-09-12 after restarting 8081 — §0.0 "Next, in order", step 2 |

`Fixtures` gained `pendingGym()`, `tokenForGymManager(gymId)` and `adminToken()`.

Worth knowing: the hero GET returns full base64 images, so every signed-out
visitor downloads them inline — one more reason file storage (§0.2 item 3)
matters.

---

### 6ac. Suspension appeals (2026-09-20) — owner decision

*A suspended account can appeal the reason it was suspended, and admin decides.*

- **A suspended client signs in now**, to an appeal-only session: `GET
  /api/auth/me`, `GET /api/auth/account-status`, the two suspension-appeal
  calls, its sessions and sign-out. A suspended coach or gym keeps its
  scanner-only list (§6-2026-09-19) and gains the same two appeal calls.
  **A suspended admin is still refused at the door** (`AuthSessionService`) —
  ask another admin. All of it is one allowlist,
  `SuspendedAccountAccess`, now per role.
- **Every suspension has a reason**: the admin suspend action requires one
  (blank → 400), the automatic one after too many reports writes its own, and
  `PATCH /api/admin/users/{id}/status` can no longer suspend at all (it has
  nowhere to take a reason). `users.suspended_at` (phase_bn) records when, for
  "suspended since".
- **The appeal**: `POST`/`GET /api/auth/suspension-appeals` — caller-scoped, no
  id in the path, because the allowlist names exact paths. Up to 1,000
  characters, one open at a time (a partial unique index, not just a check).
  It stores the suspension reason it was written against, so a history still
  reads correctly after a reinstatement and a second suspension.
- **Admin**: `GET /api/admin/appeals` is the queue — account, role, suspension
  reason, since/until, auto-suspended, the appeal, and that account's earlier
  appeals. `PATCH /api/admin/appeals/{id}/respond` is one-shot: APPROVED calls
  the ordinary reinstatement path (`UserService.setUserStatus("ACTIVE")`, so
  whatever reinstatement restores is restored), REJECTED needs a reply and
  leaves the account suspended and free to appeal again. Both notify.
- **CLOSED** is the fourth appeal status: the suspension ended some other way —
  lifted from the user list, or timed out — while the appeal was open.
- Frontend: `components/SuspensionAppeal.tsx` (reason card + appeal + history),
  used by `AccountSuspended` (client) and `SuspendedStaffHome` (coach/gym);
  both **replaced the support-email pointer**. en + ar; admin's queue is English.
- Penalty-charge appeals are a different table and a different queue
  (`penalty_appeals`, `/api/penalty-charges/*/appeals`) and are untouched.

| Check | Result |
|---|---|
| `SuspensionAppealIT`, 9 tests — written first, 8 of 9 failing on the old code | pass |
| `SuspendedAccountAccessTest` — two new tests for the client's list and the admin's empty one | pass |
| `SuspendedStaffScannerOnlyIT` — its "a suspended client cannot sign in" case now asserts the appeal-only session | pass |
| Frontend `npx tsc --noEmit`, `npx vite build`, `npm test` | pass |

---

## 7. How this work was verified

386 backend unit tests cover identity rules, Google linking, token crypto,
OAuth state, password-reset exposure, the ownership rules, the waitlist offer
actions, role authorisation, the production configuration gate, the money
paths (conservation, escrow release, penalties, concurrency) and the QR
credential path (forgery, tampering, the verification state machine,
concurrent redemption). All of them run over mocks.

Sixty-one **integration** tests (§6m–§6t, plus §6u–§6aa; `./mvnw -Pit verify`)
run against a real Postgres and cover what the unit tests structurally cannot:
that the database primitives underneath the concurrency work actually hold, that
the ownership relationships resolve to the people they name (§6t), and — since
§6z — that a list endpoint's query count does not grow with its row count, which
is only measurable against a real Hibernate over a real database. Two scenarios
— idempotency and the payment webhook — go over real HTTP on a random port,
because a servlet filter that is never invoked proves nothing.

They are still **not** a general integration suite: no controller coverage
beyond those two, and no end-to-end authorisation test — `OwnershipRelationshipIT`
asks the ownership queries directly rather than driving a request through the
guard. And each one is written
so that reverting the fix it guards makes it fail — checked once for every
behavioural test in the suite. A test that cannot fail is worth nothing here.

One test reaches into the other repo. `FrontendCallSurfaceTest` (§6s) checks a
snapshot of every call the React app can make against the real `RolePolicy`,
which is the only way a build on this side can know whether a rule names the
right party. It is a snapshot, so it goes stale silently — `npm run
call-surface` in the frontend repo rewrites it, and the test's floors catch a
file that has fallen badly behind rather than one that is a screen or two out
of date.

**CI runs both suites** on every push to `backend`. The `frontend` branch has
two workflows of its own: `build.yml` typechecks and bundles
(`npm run build` is `tsc && vite build`, and tsconfig sets `noEmit`), and
`call-surface.yml` fails when the snapshot the backend tests against no longer
matches the app (§6s).

A green frontend build is a weaker signal than it looks. There are still no
frontend tests, `noUnusedLocals` and `noUnusedParameters` are both off so dead
code compiles, and nothing renders a component. The checks with teeth for the
frontend's behaviour live on the backend branch — the integration suite, and
`FrontendCallSurfaceTest` resolving every call these screens make through the
real `RolePolicy`.

There are still **no frontend tests**, so most verification beyond those is:
boot a second instance on 8081, drive it with `curl`/Python over the real HTTP
API, and assert against the database. For the frontend, drive the real UI in
the browser preview.

**Ports — this will cost you ten minutes otherwise.** The FitLink frontend dev
server is **5173**. Port **5174 is a different project of the user's entirely**
("Tabeeby", a doctor-booking app); opening it and wondering why FitLink looks
wrong is a trap. The user usually has the backend already running on **8080**
with older code — leave it alone and use 8081.

**Signing in as a test user in the preview browser.** Clicking the login button
frequently times out against a hidden pane. Faster and more reliable: create
the user over the API, then inject the session and navigate, via
`javascript_tool`:

```js
localStorage.setItem('fitlink_session_token', '<token from /api/auth/login/password>')
localStorage.setItem('fitlink_session_user', JSON.stringify(userFromLoginResponse))
localStorage.setItem('fitlink_session_pid', '<client_profiles.id>')
localStorage.setItem('fitlink_auth_purged_v1', '1')   // skips the legacy purge
location.href = '/client/health'
```

`fitlink_session_pid` is the **profile** id, not the user id, and the login
response does not contain it — read it from `client_profiles`/`coach_profiles`.
When pane clicks time out, drive the page with `javascript_tool` instead
(`[...document.querySelectorAll('button')].find(b => b.textContent.trim() === 'X').click()`).

**If you seed or mutate dev data, snapshot first and restore after** — and write
the snapshot to a path you will not overwrite on the next round (see §5.2 for
what happens otherwise). Check for residue at the end: `auth_sessions`,
`qr_credentials`, `qr_scan_events`, unused `password_reset_tokens`, and any
balances you moved.

**Deleting a seeded booking has an order.** `penalty_charges` carries an FK
to `bookings`, so removing a coach-cancelled booking fails until the penalty
row goes first. And note coach cancellation writes **no `payments` row of type
PENALTY** — it debits `credit_balance` and writes `penalty_charges` only, so
looking for the charge in `payments` finds nothing and reads as "no penalty
was taken".

**Seeding a bookable session, since this cost real time.** The local DB has
almost no live bookings — as of 2026-08-29, two, both `COMPLETED`. To exercise
anything needing a `CONFIRMED` booking you have to make one:

- `availability_slots.start_time` is a **`time`**, not a timestamp; the date is
  a separate `slot_date` column. `WHERE start_time > now()` fails with a type
  error rather than returning nothing.
- A client may hold **one booking per coach per calendar day**. Seeding two
  bookings against the same coach needs two different `slot_date`s, and coach 1
  only has slots on a handful of Mondays.
- Users **18** (`tamerah@gmail.com`, COACH, coach profile 1) and **31**
  (`abdelrahmaneldeeb10@gmail.com`, CLIENT, client profile 2) are both in the
  known-password set from §5.2, so you can drive **both sides** of a booking
  between them — which is what the party-vs-party ownership rules need.

**`platform_account` is the table you will forget to snapshot.** Booking with
VISA credits the *whole* amount into it as escrow (`settleOrHold`), so seeding
moves money there even though nothing in `bookings`/`payments`/`coach_profiles`
points at it. A restore that covers the obvious tables still leaves it inflated
— this happened, and it silently becomes the next session's baseline. Snapshot
it explicitly, or take a full `pg_dump` (the whole DB is ~6.5 MB, so there is
no reason not to) and **verify the dump reads back before mutating anything**.

Sequences are not rolled back by `DELETE`, so a clean restore still leaves
gaps between `max(id)` and the sequence. That is normal Postgres; do not
`setval` a database the user's own instance is running against.

Decoding a QR in a test needs the real library:
```bash
java -cp "$(cat cp.txt)" DecodeQr.java pass.png   # ZXing, see the QR test notes
```

---

## 8. Where the code lives

| Concern | Package |
|---|---|
| Auth, sessions, ownership | `com.example.fitlink.auth` — `service/AuthSessionService`, `service/SessionOwnership` (**owner ids outside the path**), `web/TokenAuthenticationFilter`, `web/OwnershipGuard` (**path variables only**), `web/RolePolicy` + `web/RoleGuard` (**which role may call what; fails closed**), `repository/AccessLinkRepository` |
| QR credentials | `com.example.fitlink.qr` — `service/QrTokenService` (crypto), `QrCredentialService` (issue/verify), `QrSettlementService` (what a scan does), `QrVerificationService` (orchestration) |
| Money | `com.example.fitlink.payment` — `PaymentServiceImpl`, `EarningsCreditService`, `CashPaymentService` |
| Platform escrow | `com.example.fitlink.platform` |
| Nutrition (coach-authored only) | `com.example.fitlink.nutrition` — `CoachDietPlanServiceImpl` / `CoachGroceryListServiceImpl` hold the once-per-client-per-day cap |
| Security config | `common/config/SecurityConfig`, `common/config/WebMvcConfig` |
| Frontend: client self-view | `src/pages/client/Health.tsx` is **"My Progress"** — metrics, weight, health notes *and* workouts. Not `Reports.tsx`, which is dispute reports. |
| Frontend: 404 / errors | `src/pages/RouteFallback.tsx` — `NotFound` and `RouteError`, wired in `src/router/index.tsx` |
| Integration tests (real Postgres) | `src/test/java/com/example/fitlink/it` — `support/IntegrationTestBase` (context, truncate, the race helper), `support/Fixtures`, `support/NoBackgroundJobs`. `./mvnw -Pit verify`; see §6m |
| Provider seams | `com.example.fitlink.provider` — `payment` / `storage` / `email` / `sms`, plus `ProviderDefaults` (the auto-configuration that displaces a mock). **Nothing outside this package may name a concrete provider**, enforced by `ProviderSeamTest`. See §6r |
| Idempotency | `com.example.fitlink.common.idempotency` — `IdempotencyFilter` (HTTP), `IdempotencyService` (decision), `IdempotencyStore` (transactions). See §6q |

---

## 9. Working with the knowledge graph

Both repos have one; prefer the merged index:

```bash
graphify query "<question>" --graph /Users/deeebb/IdeaProjects/fitlink/graphify-out/merged-graph.json
```

The merge is a searchable index across both repos, **not** a connected call
graph — no edges cross the HTTP boundary, so `path "<frontend>" "<backend>"`
always fails. Grep the URL string to trace a call across it.

For the frontend → backend direction there is now something better than grep.
`src/test/resources/frontend-call-surface.json` is a machine-readable map of
every call the app makes: role, method, path, the screen it is reached from and
the `src/api/` function that issues it (§6s). It answers "who calls this
endpoint, and as what?" in one `jq`, which is the question grep is worst at:

```bash
jq -r '.[] | select(.path | test("availability")) | "\(.role) \(.method) \(.path)  <- \(.screen)"' \
   src/test/resources/frontend-call-surface.json
```

It is a snapshot, so trust it only as far as CI is green — the `call-surface`
workflow fails when it drifts.

Rebuild after changing code, then re-merge:
```bash
graphify update /Users/deeebb/IdeaProjects/fitlink
graphify update /Users/deeebb/fitlink--frontend
cd /Users/deeebb/IdeaProjects/fitlink && graphify merge-graphs \
  graphify-out/graph.json /Users/deeebb/fitlink--frontend/graphify-out/graph.json
```
Never merge into `graphify-out/graph.json` — the next `update` overwrites it.

There are also persistent memory notes at
`~/.claude/projects/-Users-deeebb-IdeaProjects-fitlink/memory/`, indexed by
`MEMORY.md`. They load automatically. If one contradicts this document, this
document is newer — but verify against the code before trusting either.
