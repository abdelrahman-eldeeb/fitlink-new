import i18n from '../i18n'
import { isNativeApp } from '../lib/platform'

// Single place that knows the backend's base URL and how to talk HTTP to
// it. Every other file in src/api/ calls through this instead of using
// fetch() directly - if auth headers or error handling ever need to
// change, this is the only file that changes.

// Empty by default, so every call is a *relative* /api/... path against
// whatever origin the page was served from. That's what makes the app work on
// a phone or through an ngrok tunnel: it used to hardcode
// http://localhost:8080, which on any device other than this Mac points the
// request at that device itself. Vite's dev-server proxy (see vite.config.ts)
// forwards /api to the real backend, so there is one origin and no CORS.
//
// Set VITE_API_BASE_URL to talk to a backend on a different origin — the
// frontend-verify launch config uses it to reach port 8081, and the iOS app
// needs it: its page is served from capacitor://localhost, where a relative
// /api path reaches no backend at all. `npm run build:ios` refuses to build
// without an https value (vite.config.ts); MISCONFIGURED_NATIVE below catches
// an iOS build made some other way. Trailing slashes are dropped so
// "https://host/" and "https://host" both work with the /api/... paths.
const BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '')

// Exported for the few call sites (PDF export links) that need a direct URL
// rather than a fetch() call - e.g. an <a href> download link.
export const API_BASE_URL = BASE_URL

/**
 * The bearer token, kept in one module-level variable rather than read from
 * localStorage on every call.
 *
 * <p>AuthContext owns the storage and pushes the value here on login, logout
 * and boot. Keeping the read out of the request path means one place decides
 * what "signed in" means, and this file never has to know the storage key.
 */
const TOKEN_KEY = 'fitlink_session_token'
let authToken: string | null = localStorage.getItem(TOKEN_KEY)

export function setAuthToken(token: string | null) {
  authToken = token
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

export function getAuthToken() {
  return authToken
}

/**
 * Called when the server says a token is no longer good.
 *
 * <p>AuthContext registers the real handler; until it does this is a no-op, so
 * a 401 during boot cannot explode before anything is listening.
 */
let onUnauthorized: () => void = () => {}
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler
}

export class ApiError extends Error {
  status: number
  body: unknown

  constructor(status: number, message: string, body: unknown) {
    super(message)
    this.status = status
    this.body = body
  }
}

/**
 * A suspended coach, gym or client is not there for anyone else — nothing can
 * be booked, bought, sent, rated or requested with them, and their pages are
 * not found (owner rules 2026-09-19). The server answers 404 with a code naming
 * the kind of account; this swaps its English message for the user's language,
 * so every screen that shows the error says "not available on FitLink"
 * without each one having to know.
 */
const UNAVAILABLE_KEYS: Record<string, string> = {
  COACH_UNAVAILABLE: 'client.unavailable.coach',
  GYM_UNAVAILABLE: 'client.unavailable.gym',
  CLIENT_UNAVAILABLE: 'client.unavailable.client',
}

function unavailableText(code: unknown): string | null {
  return typeof code === 'string' && code in UNAVAILABLE_KEYS ? i18n.t(UNAVAILABLE_KEYS[code]) : null
}

/**
 * An iOS build with no absolute API address. Every request would be answered
 * by the app's own bundle (index.html, status 200) rather than failing, so
 * screens would render nulls instead of an error. Refusing up front says what
 * is actually wrong. English only: this is a build mistake, never a user state.
 */
const MISCONFIGURED_NATIVE = isNativeApp() && !/^https?:\/\//.test(BASE_URL)

function assertConfigured() {
  if (MISCONFIGURED_NATIVE) {
    throw new ApiError(0, 'This FitLink build has no API address. Set VITE_API_BASE_URL and rebuild with npm run build:ios.', null)
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  assertConfigured()
  const response = await fetch(`${BASE_URL}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      // A header, not a cookie. Browsers never attach this to a cross-site
      // request on their own, which is what makes the API immune to CSRF by
      // construction rather than by adding tokens to every form.
      ...(authToken ? { Authorization: `Bearer ${authToken}` } : {}),
      ...options.headers,
    },
  })

  // The session is gone — expired, signed out elsewhere, or revoked because
  // the account was suspended. Clearing it here means every screen finds out
  // at once instead of each one inventing its own handling for a 401.
  if (response.status === 401) {
    onUnauthorized()
    throw new ApiError(401, 'Your session has ended. Please sign in again.', null)
  }

  // 204 No Content - nothing to parse, several PATCH/DELETE endpoints
  // return this on success (e.g. deactivate plan, close position).
  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()

  // Not every response body is JSON. Spring's CORS filter answers with the
  // plain string "Invalid CORS request", the Vite proxy answers a dead
  // backend with an HTML error page, and an unguarded JSON.parse turned
  // those into a SyntaxError rather than an ApiError - so callers fell into
  // their "unknown failure" branch and showed a generic message with no
  // status in it, hiding the real problem.
  let data: any = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = null
    }
  }

  if (!response.ok) {
    // Matches GlobalExceptionHandler's ErrorResponse shape on the backend:
    // { status, error, message, timestamp }. When the body wasn't JSON there
    // is no message to show, so fall back to the status and keep the raw
    // text on .body for debugging.
    const message = unavailableText(data?.error) || data?.message || `Request failed with status ${response.status}`
    throw new ApiError(response.status, message, data ?? text)
  }

  return data as T
}

/**
 * An authenticated binary download, for images an `<img src>` cannot fetch.
 *
 * The bearer token travels in a header and a browser never adds one to an
 * `<img>` request, so an image behind auth answers 401 there. Fetching it here
 * sends the header; the caller turns the blob into an object URL and revokes
 * it when done.
 */
async function requestBlob(path: string): Promise<Blob> {
  assertConfigured()
  const response = await fetch(`${BASE_URL}${path}`, {
    headers: authToken ? { Authorization: `Bearer ${authToken}` } : {},
  })
  if (response.status === 401) {
    onUnauthorized()
    throw new ApiError(401, 'Your session has ended. Please sign in again.', null)
  }
  if (!response.ok) {
    // A refusal is JSON even on an image route — a client in debt is refused
    // a pass image as OUTSTANDING_DEBT — so keep the body for callers to read.
    const data = await response.json().catch(() => null)
    throw new ApiError(response.status, data?.message || `Request failed with status ${response.status}`, data)
  }
  return response.blob()
}

/**
 * A key naming one attempt at an operation, stable across retries of it.
 *
 * The server executes a given key once per user and replays the stored
 * response for any duplicate — so a double-tapped Buy button, or a retry after
 * a timeout the client could not tell from a failure, cannot buy twice. The
 * key has to be generated where the *attempt* begins, not inside the request,
 * or a retry would invent a new one and defeat the whole thing.
 *
 * `crypto.randomUUID` is unavailable on insecure non-localhost origins (an
 * ngrok tunnel over plain http, a phone hitting the LAN address), where it is
 * simply undefined rather than throwing — so there is a fallback, and it does
 * not need to be cryptographically strong. It needs to be unique per attempt.
 */
export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `k-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`
}

export const api = {
  get: <T>(path: string) => request<T>(path, { method: 'GET' }),
  post: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'POST', body: body !== undefined ? JSON.stringify(body) : undefined }),
  /**
   * A POST that is safe to retry. Pass the *same* key to retry the same
   * attempt; pass a new one to mean "do it again".
   */
  postIdempotent: <T>(path: string, idempotencyKey: string, body?: unknown) =>
    request<T>(path, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    }),
  patch: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PATCH', body: body !== undefined ? JSON.stringify(body) : undefined }),
  put: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PUT', body: body !== undefined ? JSON.stringify(body) : undefined }),
  delete: <T>(path: string) => request<T>(path, { method: 'DELETE' }),
  /** See requestBlob. */
  blob: (path: string) => requestBlob(path),
}
