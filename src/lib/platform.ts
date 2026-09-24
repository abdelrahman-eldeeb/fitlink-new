import { Capacitor } from '@capacitor/core'

/**
 * Whether FitLink is running inside its native iOS app rather than a browser.
 *
 * The one question the rest of the app asks about where it is. Inside the app
 * the page is served from `capacitor://localhost`, which changes three things
 * a browser never has to think about: a relative `/api` path goes nowhere
 * (api/client.ts), `window.location.origin` is not a link anyone else can open
 * (publicWebOrigin below), and Google refuses to sign in from an embedded web
 * view (googleIdentity.ts).
 *
 * `src/lib/health` keeps its own window-global check on purpose — it runs under
 * `npm test` in plain Node, without this import.
 */
export function isNativeApp(): boolean {
  return Capacitor.isNativePlatform()
}

/**
 * The web address a link meant for someone else should start with — a referral
 * link, say — or null when there is none to give.
 *
 * In a browser that is simply the page's own origin. In the app it is
 * `VITE_PUBLIC_WEB_URL`, the deployed web frontend; left unset (no public web
 * host exists yet) there is no honest link to build, and callers fall back to
 * whatever they can share without one.
 */
export function publicWebOrigin(): string | null {
  const configured = (import.meta.env.VITE_PUBLIC_WEB_URL || '').replace(/\/+$/, '')
  if (configured) return configured
  return isNativeApp() ? null : window.location.origin
}
