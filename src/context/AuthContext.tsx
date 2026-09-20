import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { authApi } from '../api/auth'
import { setAuthToken, setUnauthorizedHandler } from '../api/client'
import { usersApi } from '../api/users'
import { coachesApi } from '../api/coaches'
import { gymsApi } from '../api/gyms'
import { ApiError } from '../api/client'
import type { UserResponse } from '../types'

interface AuthState {
  user: UserResponse | null
  profileId: number | null
  loading: boolean
  suspended: boolean
}

interface AuthContextValue extends AuthState {
  loginOrCheckSession: () => Promise<UserResponse | null>
  completeSession: (user: UserResponse) => Promise<void>
  setSession: (user: UserResponse, profileId: number | null) => void
  logout: () => void
  logoutEverywhere: () => Promise<void>
}

// Session keys, persisting a real login (password or Google) across
// page refreshes.
const SESSION_USER_KEY = 'fitlink_session_user'
const SESSION_PID_KEY  = 'fitlink_session_pid'

/*
 * REMOVED: the 'fitlink_google_id' device id and the auto-login built on
 * it.
 *
 * It generated `dev-<uuid>` into localStorage and posted it to
 * /api/auth/login, which returned whichever account held that string.
 * It was never Google and proved nothing — whoever held the value got
 * the account. Its visible symptom was opening the app and landing
 * silently inside somebody else's account (a leftover gym manager from
 * earlier testing) instead of the welcome screen, because the id in the
 * browser still matched a real row.
 *
 * The purge below runs once per browser to clear that key and any
 * session it may have established, since there is no way after the fact
 * to tell a session created by real login from one created by the device
 * id. The cost is a single re-login; the alternative is leaving ghost
 * sessions in place.
 */
const LEGACY_DEVICE_ID_KEY = 'fitlink_google_id'
const STORAGE_PURGE_KEY    = 'fitlink_auth_purged_v1'

function purgeLegacyDeviceLoginOnce() {
  if (localStorage.getItem(STORAGE_PURGE_KEY)) return
  localStorage.removeItem(LEGACY_DEVICE_ID_KEY)
  localStorage.removeItem(SESSION_USER_KEY)
  localStorage.removeItem(SESSION_PID_KEY)
  localStorage.setItem(STORAGE_PURGE_KEY, '1')
}

// The authenticated user + profileId are stored here and restored on
// mount without any API call, which is what keeps a login surviving a
// refresh.
function saveSession(user: UserResponse, profileId: number | null) {
  localStorage.setItem(SESSION_USER_KEY, JSON.stringify(user))
  localStorage.setItem(SESSION_PID_KEY, profileId === null ? '' : String(profileId))
}

function loadSavedSession(): { user: UserResponse; profileId: number | null } | null {
  try {
    const raw = localStorage.getItem(SESSION_USER_KEY)
    if (!raw) return null
    const user = JSON.parse(raw) as UserResponse
    const pidRaw = localStorage.getItem(SESSION_PID_KEY)
    const profileId = pidRaw ? (Number(pidRaw) || null) : null
    return { user, profileId }
  } catch {
    return null
  }
}

function clearSavedSession() {
  // The token goes with everything else. Leaving it behind would mean a
  // "signed out" app still holding a working credential in localStorage.
  setAuthToken(null)
  localStorage.removeItem(SESSION_USER_KEY)
  localStorage.removeItem(SESSION_PID_KEY)
}

const AuthContext = createContext<AuthContextValue | null>(null)

/**
 * A suspended coach or gym keeps a signed-in session for the QR scanner alone
 * (owner decision 2026-09-19): the server answers it on sign-out, its sessions,
 * its account status and the scanner, and refuses everything else. So its token
 * is kept — unlike a suspended client's, which reaches nothing — and the router
 * shows the restricted screen instead of the app. No profile id: resolving one
 * is a call the restricted session may not make, and nothing there needs it.
 */
export function keepsScanner(user: UserResponse | null): boolean {
  return !!user && user.status === 'SUSPENDED' && (user.role === 'COACH' || user.role === 'GYM_MANAGER')
}

/**
 * A suspended account that keeps a (restricted) signed-in session: the coach's
 * and gym's scanner-only one above, and since the owner decision of 2026-09-20
 * a client's too — it signs in to see why it is suspended and to appeal, and
 * the server answers it on that and sign-out alone. A suspended admin's session
 * reaches nothing, so its token is dropped.
 */
export function keepsSession(user: UserResponse | null): boolean {
  return !!user && user.status === 'SUSPENDED' && user.role !== 'ADMIN'
}

async function resolveProfileId(user: UserResponse): Promise<number | null> {
  switch (user.role) {
    case 'CLIENT': {
      const profile = await usersApi.getClientProfile(user.id)
      return profile.id
    }
    case 'COACH': {
      const profile = await coachesApi.getByUserId(user.id)
      return profile.id
    }
    case 'GYM_MANAGER': {
      const gym = await gymsApi.getByManagerId(user.id)
      return gym.id
    }
    case 'ADMIN':
      return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({
    user: null,
    profileId: null,
    loading: true,
    suspended: false,
  })

  async function loginOrCheckSession(): Promise<UserResponse | null> {
    purgeLegacyDeviceLoginOnce()

    // Restore a stored session — this is what keeps password
    // users logged in across refreshes. Skip Google API call entirely if
    // a session already exists.
    const saved = loadSavedSession()
    if (saved) {
      // Re-check status fresh from the backend — the cached copy can be
      // stale in either direction (suspended since the last save, or
      // re-enabled since then), and a suspension should take effect on
      // the user's next app open, not just their next login.
      try {
        // /api/auth/me, not a lookup by the id we have cached: the id in
        // localStorage is editable, the session behind the token is not. This
        // is also where a session revoked while the tab was closed — by a
        // suspension, a password change, or signing out elsewhere — surfaces.
        const fresh = await authApi.me()
        if (keepsSession(fresh)) {
          saveSession(fresh, null)
          setState({ user: fresh, profileId: null, loading: false, suspended: true })
          return null
        }
        if (fresh.status === 'SUSPENDED') {
          // Only a suspended admin could land here, and the server refuses its
          // session (so in practice /me answers 401 first). Keep the user in
          // state so AccountSuspended can say so; drop the useless token.
          clearSavedSession()
          setState({ user: fresh, profileId: saved.profileId, loading: false, suspended: true })
          return null
        }
        // Signed in while suspended there was no profile id to keep; reinstated,
        // this is the first chance to look it up.
        const profileId = saved.profileId ?? (fresh.role === 'ADMIN' ? null : await resolveProfileId(fresh))
        saveSession(fresh, profileId)
        setState({ user: fresh, profileId, loading: false, suspended: false })
        return fresh
      } catch (err) {
        // A 401 is the server saying this session is over, and falling back to
        // the cached user there would show a signed-in shell whose every
        // request then fails. Only a genuine network failure earns the
        // fallback — that one is worth not locking somebody out over.
        if (err instanceof ApiError && err.status === 401) {
          clearSavedSession()
          setState({ user: null, profileId: null, loading: false, suspended: false })
          return null
        }
        setState({ user: saved.user, profileId: saved.profileId, loading: false, suspended: false })
        return saved.user
      }
    }

    // No stored session means signed out. There is deliberately no
    // fallback here any more: the old one logged the visitor into
    // whichever account matched a locally-generated id, which is how
    // opening the app could drop someone into a stranger's account.
    // Signed out now means the welcome screen, as it should.
    setState({ user: null, profileId: null, loading: false, suspended: false })
    return null
  }

  function setSession(user: UserResponse, profileId: number | null) {
    if (user.status === 'SUSPENDED') {
      if (keepsSession(user)) saveSession(user, null)
      else clearSavedSession()
      setState({ user, profileId: null, loading: false, suspended: true })
      return
    }
    saveSession(user, profileId)
    setState({ user, profileId, loading: false, suspended: false })
  }

  async function completeSession(user: UserResponse) {
    if (user.status === 'SUSPENDED') {
      if (keepsSession(user)) saveSession(user, null)
      else clearSavedSession()
      setState((s) => ({ ...s, user, profileId: null, loading: false, suspended: true }))
      return
    }
    const profileId = await resolveProfileId(user)
    saveSession(user, profileId)
    setState((s) => ({ ...s, user, profileId, loading: false, suspended: false }))
  }

  function logout() {
    // Tell the server first so the session row is actually revoked, then clear
    // locally regardless of whether that call landed. A logout that only
    // forgets the token on this device leaves a live credential behind.
    authApi.logout().catch(() => {})
    clearSavedSession()
    setState({ user: null, profileId: null, loading: false, suspended: false })
  }

  /**
   * Sign out of every device, this one included.
   *
   * <p>Unlike {@link logout} this one does <em>not</em> swallow the failure,
   * and the difference matters. Ordinary sign-out clears the device in front of
   * you whatever the server said, because the worst case is one stale row. This
   * is somebody acting on "another person has my password", and clearing the
   * local session while the revocation silently failed would show them a login
   * screen that means nothing — every other device still signed in, and no way
   * for them to know. So it awaits the call and lets the error reach the caller,
   * which shows it. Local state is cleared only once the server has agreed.
   */
  async function logoutEverywhere() {
    await authApi.logoutAll()
    clearSavedSession()
    setState({ user: null, profileId: null, loading: false, suspended: false })
  }

  // Any 401 from anywhere in the app ends the session here, so no screen has
  // to invent its own handling for one.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      clearSavedSession()
      setState({ user: null, profileId: null, loading: false, suspended: false })
    })
  }, [])

  useEffect(() => {
    loginOrCheckSession().catch(() => setState((s) => ({ ...s, loading: false })))
  }, [])

  return (
    <AuthContext.Provider value={{ ...state, loginOrCheckSession, completeSession, setSession, logout, logoutEverywhere }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
