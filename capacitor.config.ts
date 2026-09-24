import type { CapacitorConfig } from '@capacitor/cli'

/**
 * The iOS shell around the same React build the browser gets.
 *
 * There is one frontend. `npm run build:ios` writes it to dist/ with the iOS
 * API address baked in (see .env.example and vite.config.ts), and `cap sync
 * ios` copies dist/ into the Xcode project. Nothing here points at a dev
 * server: the app on the phone runs the built files, so it keeps working with
 * the Mac's Vite server stopped.
 *
 * Android is deliberately absent.
 */
const config: CapacitorConfig = {
  appId: 'com.fitlink.app',
  appName: 'FitLink',
  webDir: 'dist',
  ios: {
    // The web layout already pads itself with env(safe-area-inset-*) under
    // viewport-fit=cover (index.html, .app-shell). Letting iOS inset the web
    // view as well would pad the notch twice.
    contentInset: 'never',
  },
}

export default config
