import type { CapacitorConfig } from '@capacitor/cli'
import { loadEnv } from 'vite'

/**
 * The iOS shell around the same React build the browser gets.
 *
 * There is one frontend. `npm run build:ios` writes it to dist/ with the iOS
 * API address baked in (see .env.example and vite.config.ts), and `cap sync
 * ios` copies dist/ into the Xcode project.
 *
 * Android is deliberately absent.
 *
 * <h2>Remote frontend (development only)</h2>
 * With CAP_SERVER_URL set in .env.ios.local, the app loads its screens from
 * that address instead of from the copy inside the app, so a frontend change
 * reaches every installed phone the next time FitLink opens — no Xcode, no
 * cable. `npm run ios:publish` builds what that address serves and
 * `npm run ios:serve` serves it (docs/IOS.md). Native changes (plugins,
 * Info.plist, entitlements) still need a reinstall.
 *
 * Never for an App Store build: the app would show nothing offline, and a
 * store app is expected to carry its own UI. Unset CAP_SERVER_URL and run
 * `npm run ios:build` to go back to the bundled copy.
 */
const serverUrl = (loadEnv('ios', process.cwd(), 'CAP_').CAP_SERVER_URL || '').replace(/\/+$/, '')
if (serverUrl && !serverUrl.startsWith('https://')) {
  throw new Error(`CAP_SERVER_URL must be an https:// address (got "${serverUrl}").`)
}

const config: CapacitorConfig = {
  appId: 'com.fitlink.app',
  appName: 'FitLink',
  webDir: 'dist',
  ...(serverUrl
    ? {
        server: {
          url: serverUrl,
          // Bundled with the app (public/offline.html), so it shows even
          // when the Mac serving the screens is asleep or offline.
          errorPath: 'offline.html',
        },
      }
    : {}),
  ios: {
    // The web layout already pads itself with env(safe-area-inset-*) under
    // viewport-fit=cover (index.html, .app-shell). Letting iOS inset the web
    // view as well would pad the notch twice.
    contentInset: 'never',
  },
}

export default config
