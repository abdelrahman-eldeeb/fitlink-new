/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL: string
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
