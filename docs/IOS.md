# FitLink on iPhone (Capacitor, iOS only)

The iOS app is the **same React build** as the website, wrapped by Capacitor
8. There is no second frontend and no Swift UI. Android and PWA are not set up.

```
Browser dev:  React (Vite :5173) ──/api proxy──▶ Spring :8080 ──▶ Postgres :5434
iPhone dev:   FitLink.app (built React, capacitor://localhost)
                 ──HTTPS──▶ Cloudflare Tunnel ──▶ Spring localhost:8080 ──▶ Postgres (local only)
Later:        FitLink.app ──HTTPS──▶ https://api.fitlink.com ──▶ hosted Spring ──▶ hosted Postgres
```

The phone only ever talks HTTPS to Spring. Postgres is never exposed.

| | |
|---|---|
| App name | FitLink |
| Bundle ID | `com.fitlink.app` (`capacitor.config.ts` and the Xcode target) |
| Minimum iOS | 15.0 |
| Native plugins | `@capacitor/status-bar` only |
| Dependency manager | Swift Package Manager (no CocoaPods) |

## Configuration

All frontend settings are `VITE_*` variables, which means **they are public**:
Vite bakes them into the JavaScript. Secrets live only in the backend. See
`.env.example`.

| File (gitignored) | Used by | `VITE_API_BASE_URL` |
|---|---|---|
| `.env.local` | `npm run dev`, `npm run build` | empty, so `/api` goes through Vite's proxy to :8080 |
| `.env.ios.local` | `npm run build:ios`, `npm run ios:build` | `https://<tunnel-host>` (**required**, https only) |

`npm run build:ios` refuses to build without an https value. An iOS build made
any other way without one refuses every request with a message saying so
(`src/api/client.ts`).

## Commands

```bash
npm run ios:build      # tsc + vite build --mode ios + cap sync ios
npm run ios:open       # open ios/App/App.xcodeproj in Xcode
npm run cap:sync       # re-copy dist/ into the iOS project only
npm run ios:publish    # build what phones load remotely (dist-remote/)
npm run ios:serve      # serve it on :4180 for the tunnel
```

`npm run dev` and `npm run build` are unchanged.

## What behaves differently inside the app

| Feature | In the app | Why |
|---|---|---|
| Google sign-in | Hidden; email and password work | Google refuses OAuth in embedded web views, and `capacitor://localhost` can't be an authorised origin. Fixing it needs a native Google Sign-In SDK. |
| Referral link | Hidden unless `VITE_PUBLIC_WEB_URL` is set | The page origin is `capacitor://localhost`, which nobody else can open. Registration only reads the code from the link. |
| Status bar | Follows FitLink's theme, and stays light on Welcome | FitLink ignores the phone's dark mode, so iOS's own choice would be unreadable. |
| QR scanner | Camera via `getUserMedia`; iOS asks permission once | `NSCameraUsageDescription` is in `Info.plist`. |
| Strava (My Runs) | **Does not complete.** Connect opens Safari, and the callback returns to `fitlink.frontend.base-url` (a web URL), not the app. | Needs a deep link or universal link back into the app. Not built. |
| PDF export and health-note download | **Unverified.** WKWebView may ignore `<a download>` of a blob. | Needs a device test. The likely fix is the Share sheet via `@capacitor/share` + `@capacitor/filesystem`. |
| Health & Steps | Shows "Step tracking isn't available in this version" | The HealthKit plugin in `native/health/ios` is deliberately not added yet. No health permission is requested. |
| Push notifications | None; in-app polling as on the web | The backend has no push transport. |

## CORS

The app's origin is `capacitor://localhost` on every iPhone. The backend
accepts it as one exact origin among the development patterns
(`SecurityConfig`), with no credentials and no wildcard. The tunnel hostname
is the **target**, not an origin, so it needs no CORS entry.

For production, `capacitor://localhost` has to go into
`fitlink.security.cors.allowed-origins`, but `ProductionSafetyCheck` currently
rejects any non-https origin. Decide that when there is a production app.

## Updating phones without Xcode (development only)

Installed phones can load their screens from the Mac instead of from the copy
inside the app, so a frontend change reaches every phone the next time FitLink
opens: no cable, no Xcode, any distance.

```
iPhone app ──HTTPS──▶ app-dev.fitlinkapp.org ──tunnel──▶ npm run ios:serve (:4180, dist-remote/)
   └──── API calls ──▶ api-dev.fitlinkapp.org ──tunnel──▶ Spring :8080
```

| Piece | Where |
|---|---|
| `CAP_SERVER_URL=https://app-dev.fitlinkapp.org` | `.env.ios.local`, read by `capacitor.config.ts` at `cap sync` |
| `app-dev.fitlinkapp.org` → `localhost:4180` | `~/.cloudflared/config.yml`; Host presented as `localhost` because Vite's preview refuses unknown hosts |
| CORS origin `https://app-dev.fitlinkapp.org` | backend `application-local.properties` (gitignored) |
| Offline page | `public/offline.html`, bundled, shown only when the phone has no internet |

**Every session**, on the Mac: Postgres, the backend, then

```bash
cloudflared tunnel run fitlink-dev
```
```bash
cd /Users/deeebb/fitlink--frontend && npm run ios:serve
```

**After a frontend change:**

```bash
cd /Users/deeebb/fitlink--frontend && npm run ios:publish
```

Phones get it the next time FitLink is closed and reopened. HTML is served
`no-cache`; scripts have new names every build, so Cloudflare's 4-hour cache on
them never serves an old one.

**Still needs a reinstall (`npm run ios:build`, then Run in Xcode):** a new or
changed Capacitor plugin, `Info.plist`, entitlements, the icon, or a change to
`CAP_SERVER_URL` itself. A free Apple ID's 7-day expiry also still applies.

**What users see when it can't load:**
- **Phone offline:** the bundled offline page.
- **Mac asleep, or `ios:serve` or the tunnel stopped:** Cloudflare's own error page, because Cloudflare still answers.
- **Backend stopped:** the app loads, but every request fails.

**Switching changes the app's storage origin** (from `capacitor://localhost` to
`https://app-dev.fitlinkapp.org`), so everyone signs in once more after the
first install with it, and Health & Steps has to be connected again.

**Turning it off:** delete `CAP_SERVER_URL` from `.env.ios.local`, run
`npm run ios:build`, and Run in Xcode. Never ship an App Store build with it.

## Regenerating the icon and launch screen

```bash
python3 scripts/trim-logo.py
```

This writes the web icons and, once `ios/` exists, `AppIcon-512@2x.png`
(1024px, opaque) and the launch image, all from
`design-system/fitlink/logo-source.jpg`.
