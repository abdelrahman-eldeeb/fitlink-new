/// <reference types="vite/client" />

interface ImportMetaEnv {
  /**
   * Origin of the Spring backend, e.g. https://api.fitlink.com — no /api
   * suffix. Empty in browser dev, where Vite's proxy serves /api on the page's
   * own origin. Required for the iOS app (`npm run build:ios` checks it).
   */
  readonly VITE_API_BASE_URL: string
  /**
   * The deployed web frontend's origin, for links meant for other people
   * (referral links). Optional: a browser falls back to its own origin; the
   * iOS app, whose origin is capacitor://localhost, shows no link without it.
   */
  readonly VITE_PUBLIC_WEB_URL?: string
  /**
   * Google OAuth 2.0 Web-application client ID, used by Google Identity
   * Services to mint the ID token our backend verifies.
   *
   * A client ID is public by design — it ships in the page and is not a
   * secret. The client SECRET is never here; it lives only in the
   * backend's gitignored application-local.properties.
   */
  readonly VITE_GOOGLE_CLIENT_ID: string
  /**
   * Google Maps JS API key. Also public by necessity (the browser must
   * send it), which is exactly why it MUST be restricted by HTTP
   * referrer in the Google Cloud console — that restriction, not
   * secrecy, is what stops someone else billing your project.
   */
  readonly VITE_GOOGLE_MAPS_API_KEY: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
