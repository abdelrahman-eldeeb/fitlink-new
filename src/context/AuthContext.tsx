import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { authApi } from '../api/auth'
import { usersApi } from '../api/users'
import { coachesApi } from '../api/coaches'
import { gymsApi } from '../api/gyms'
import { ApiError } from '../api/client'
import type { UserResponse } from '../types'

interface AuthState {
  user: UserResponse | null
  profileId: number | null
  googleId: string | null
  loading: boolean
  suspended: boolean
}

interface AuthContextValue extends AuthState {
  loginOrCheckSession: () => Promise<UserResponse | null>
  completeSession: (user: UserResponse) => Promise<void>
  setSession: (user: UserResponse, profileId: number | null, googleId: string) => void
  logout: () => void
}

// Two storage keys: Google device-id for auto-login; session keys to
// persist any login (password OR Google) across page refreshes.
const GOOGLE_ID_KEY    = 'fitlink_google_id'
const SESSION_USER_KEY = 'fitlink_session_user'
const SESSION_PID_KEY  = 'fitlink_session_pid'

function getOrCreateGoogleId(): string {
  let id = localStorage.getItem(GOOGLE_ID_KEY)
  if (!id) {
    id = `dev-${crypto.randomUUID()}`
    localStorage.setItem(GOOGLE_ID_KEY, id)
  }
  return id
}

// Bug fix: previously only the googleId was persisted, so password-only
// users (whose account has googleId = null) were logged out on every
// refresh because loginOrCheckSession() called authApi.login({googleId})
// which returned 404 — no account matched that device id.
// Now the authenticated user + profileId are stored in localStorage and
// restored on mount without any API call.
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
  localStorage.removeItem(SESSION_USER_KEY)
  localStorage.removeItem(SESSION_PID_KEY)
}

const AuthContext = createContext<AuthContextValue | null>(null)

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
    googleId: null,
    loading: true,
    suspended: false,
  })

  async function loginOrCheckSession(): Promise<UserResponse | null> {
    const googleId = getOrCreateGoogleId()

    // Step 1: restore localStorage session — this is what keeps password
    // users logged in across refreshes. Skip Google API call entirely if
    // a session already exists.
    const saved = loadSavedSession()
    if (saved) {
      // Re-check status fresh from the backend — the cached copy can be
      // stale in either direction (suspended since the last save, or
      // re-enabled since then), and a suspension should take effect on
      // the user's next app open, not just their next login.
      try {
        const fresh = await usersApi.getById(saved.user.id)
        if (fresh.status === 'SUSPENDED') {
          // Keep the (suspended) user in state rather than nulling it out -
          // AccountSuspended.tsx needs the id/reason to show why and let the
          // user submit an appeal. Session storage is cleared so a plain
          // page refresh doesn't silently restore access if reactivated
          // elsewhere without a fresh status check.
          clearSavedSession()
          setState({ user: fresh, profileId: saved.profileId, googleId, loading: false, suspended: true })
          return null
        }
        saveSession(fresh, saved.profileId)
        setState({ user: fresh, profileId: saved.profileId, googleId, loading: false, suspended: false })
        return fresh
      } catch {
        // Backend unreachable — fall back to the cached session rather
        // than locking the user out over a network hiccup.
        setState({ user: saved.user, profileId: saved.profileId, googleId, loading: false, suspended: false })
        return saved.user
      }
    }

    // Step 2: no stored session — try Google auto-login for users who
    // originally registered with Google and never stored a session yet.
    try {
      const user = await authApi.login({ googleId })
      if (user.status === 'SUSPENDED') {
        setState({ user, profileId: null, googleId, loading: false, suspended: true })
        return null
      }
      const profileId = await resolveProfileId(user)
      saveSession(user, profileId)
      setState({ user, profileId, googleId, loading: false, suspended: false })
      return user
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setState({ user: null, profileId: null, googleId, loading: false, suspended: false })
        return null
      }
      throw err
    }
  }

  function setSession(user: UserResponse, profileId: number | null, googleId: string) {
    if (user.status === 'SUSPENDED') {
      setState({ user, profileId: null, googleId, loading: false, suspended: true })
      return
    }
    saveSession(user, profileId)
    setState({ user, profileId, googleId, loading: false, suspended: false })
  }

  async function completeSession(user: UserResponse) {
    if (user.status === 'SUSPENDED') {
      setState((s) => ({ ...s, user, profileId: null, loading: false, suspended: true }))
      return
    }
    const profileId = await resolveProfileId(user)
    saveSession(user, profileId)
    setState((s) => ({ ...s, user, profileId, loading: false, suspended: false }))
  }

  function logout() {
    localStorage.removeItem(GOOGLE_ID_KEY)
    clearSavedSession()
    setState({ user: null, profileId: null, googleId: null, loading: false, suspended: false })
  }

  useEffect(() => {
    loginOrCheckSession().catch(() => setState((s) => ({ ...s, loading: false })))
  }, [])

  return (
    <AuthContext.Provider value={{ ...state, loginOrCheckSession, completeSession, setSession, logout }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
