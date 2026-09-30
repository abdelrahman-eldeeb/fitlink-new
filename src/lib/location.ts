/**
 * The client's current position — the one location source every
 * location-aware surface reads (Home rails, Explore lists, Explore maps).
 *
 * What this is, and is not:
 *  - It is the phone's CURRENT position, used as search input: rounded, sent
 *    as query parameters to the discovery endpoints, and forgotten. It is held
 *    in memory only — never written to storage, never sent anywhere else, never
 *    kept as a history.
 *  - It is never a provider's location. Gyms and coaches have fixed pins that
 *    the server stores; nothing here can change them.
 *
 * Refresh without tracking: a position is asked for when a screen that uses it
 * opens, when the app comes back to the foreground, and every couple of
 * minutes while such a screen stays open — each time only if the last fix is
 * older than MAX_AGE_MS. One request at a time; no watchPosition, so no
 * continuous GPS. A client who moves gets new results on the next refresh.
 *
 * Framework-free so it can be tested with a fake geolocation and clock; the
 * React side is useCurrentLocation.ts.
 */

export type LocationStatus =
  /** Nothing asked yet. */
  | 'idle'
  /** A request is out (the permission prompt may be showing). */
  | 'requesting'
  /** A position is held. */
  | 'granted'
  /** The client said no, now or earlier. Not asked again automatically. */
  | 'denied'
  /** The device/browser has no geolocation at all. */
  | 'unavailable'
  /** Asked, allowed, but no fix came (timeout, no signal). */
  | 'error'

/** What the browser's Permissions API says, when it says anything. */
export type PermissionHint = 'checking' | 'granted' | 'prompt' | 'denied' | 'unsupported'

export interface Position {
  latitude: number
  longitude: number
  /** Metres, as the device reports it. A coarse (approximate) fix is still used. */
  accuracy: number | null
  timestamp: number
}

export interface LocationState {
  status: LocationStatus
  position: Position | null
  permission: PermissionHint
}

/** A fix younger than this is reused rather than asking the GPS again. */
export const MAX_AGE_MS = 60_000
/** Bounded wait for a fix once permission is given. */
export const TIMEOUT_MS = 10_000
/** Background refresh cadence while a location screen is open and visible. */
export const REFRESH_EVERY_MS = 120_000

/* Structural types for what we use of the browser APIs, so tests can pass fakes. */
export interface GeoLike {
  getCurrentPosition(
    success: (p: { coords: { latitude: number; longitude: number; accuracy?: number | null }; timestamp: number }) => void,
    failure: (e: { code: number }) => void,
    options?: { enableHighAccuracy?: boolean; timeout?: number; maximumAge?: number },
  ): void
}
export interface PermissionStatusLike { state: string; onchange: (() => void) | null }
export interface PermissionsLike {
  query(d: { name: 'geolocation' }): Promise<PermissionStatusLike>
}

export interface LocationDeps {
  geolocation: GeoLike | null
  permissions: PermissionsLike | null
  now: () => number
}

/** GeolocationPositionError codes. */
const PERMISSION_DENIED = 1

export function createLocationStore(deps: LocationDeps) {
  let state: LocationState = {
    status: deps.geolocation ? 'idle' : 'unavailable',
    position: null,
    permission: deps.permissions ? 'checking' : 'unsupported',
  }
  const listeners = new Set<() => void>()
  let inFlight = false
  let permissionWatched = false

  function set(next: Partial<LocationState>) {
    state = { ...state, ...next }
    listeners.forEach(l => l())
  }

  function applyPermission(raw: string) {
    const permission: PermissionHint =
      raw === 'granted' || raw === 'prompt' || raw === 'denied' ? raw : 'unsupported'
    set({ permission })
    // Denied in the browser's settings: say so without firing a request that
    // could only fail.
    if (permission === 'denied' && state.status !== 'granted') set({ status: 'denied' })
  }

  /** Reads the permission once, and follows later changes (the client turning
   *  location on in settings brings the nearby results back without a reload). */
  function watchPermission() {
    if (permissionWatched || !deps.permissions) return
    permissionWatched = true
    let query: Promise<PermissionStatusLike>
    try {
      query = deps.permissions.query({ name: 'geolocation' })
    } catch {
      // Some WebViews expose the API but refuse 'geolocation' synchronously.
      set({ permission: 'unsupported' })
      return
    }
    query
      .then(status => {
        applyPermission(status.state)
        status.onchange = () => {
          applyPermission(status.state)
          if (status.state === 'granted') refresh({ force: true })
        }
      })
      .catch(() => set({ permission: 'unsupported' }))
  }

  /**
   * Ask for a fresh position if one is due. Safe to call from every render
   * path: it does nothing while a request is out, while the last fix is still
   * fresh, or after the client refused (unless forced by their own tap).
   */
  function refresh(opts: { force?: boolean } = {}) {
    watchPermission()
    const geo = deps.geolocation
    if (!geo) return
    if (inFlight) return
    if (state.status === 'denied' && !opts.force) return
    if (!opts.force && state.position && deps.now() - state.position.timestamp < MAX_AGE_MS) return

    inFlight = true
    if (!state.position) set({ status: 'requesting' })
    geo.getCurrentPosition(
      p => {
        inFlight = false
        set({
          status: 'granted',
          position: {
            latitude: p.coords.latitude,
            longitude: p.coords.longitude,
            accuracy: p.coords.accuracy ?? null,
            // The browser's own timestamp can be a cached fix's; what matters
            // for "is this fresh" is when we received it.
            timestamp: deps.now(),
          },
        })
      },
      e => {
        inFlight = false
        if (e.code === PERMISSION_DENIED) {
          set({ status: 'denied', position: null })
        } else if (!state.position) {
          set({ status: 'error' })
        }
        // A failed refresh while a position is held keeps the old one: a
        // tunnel is not a reason to empty the Home page.
      },
      // Low accuracy is enough to rank gyms and saves battery; a cached fix up
      // to MAX_AGE_MS old is fine.
      { enableHighAccuracy: false, timeout: TIMEOUT_MS, maximumAge: MAX_AGE_MS },
    )
  }

  return {
    getState: () => state,
    subscribe(listener: () => void) {
      listeners.add(listener)
      return () => { listeners.delete(listener) }
    },
    refresh,
  }
}

export type LocationStore = ReturnType<typeof createLocationStore>

/**
 * The position as sent to the server: rounded to 3 decimals (~100 m). Enough
 * to rank gyms across a city, less precise than the device's fix, and stable
 * under GPS jitter — so a client standing still does not refetch.
 */
export function queryPoint(state: LocationState): { latitude: number; longitude: number } | null {
  if (!state.position) return null
  return {
    latitude: Math.round(state.position.latitude * 1000) / 1000,
    longitude: Math.round(state.position.longitude * 1000) / 1000,
  }
}

/**
 * Whether a screen should fetch now, or wait a moment for a position.
 *
 * It waits only when a position is known to be coming: permission already
 * granted and a request out (bounded by TIMEOUT_MS), or the permission still
 * being read. Otherwise — a prompt the client hasn't answered, a refusal, no
 * GPS — it fetches the ordinary results straight away, and refetches once if a
 * position arrives. A screen never hangs on a prompt nobody answers.
 */
export function isSettled(state: LocationState): boolean {
  if (state.position) return true
  if (state.status === 'denied' || state.status === 'unavailable' || state.status === 'error') return true
  if (state.permission === 'checking') return false
  if (state.permission === 'granted') return state.status !== 'requesting' && state.status !== 'idle'
  return true
}
