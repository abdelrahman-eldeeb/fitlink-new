import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { authApi } from '../api/auth'
import { usersApi } from '../api/users'
import { coachesApi } from '../api/coaches'
import { gymsApi } from '../api/gyms'
import { ApiError } from '../api/client'
import type { UserResponse } from '../types'

interface AuthState {
  user: UserResponse | null
  // The id every other endpoint actually needs - clientProfileId for a
  // client, coachProfileId for a coach, gymId for a gym manager, null for
  // admin (admin endpoints only ever need userId, never a profile id).
  profileId: number | null
  googleId: string | null
  loading: boolean
}

interface AuthContextValue extends AuthState {
  loginOrCheckSession: () => Promise<UserResponse | null>
  // Resolves profileId for you, then sets the session - what Login.tsx and
  // every Register*.tsx page should call instead of doing the
  // resolveProfileId dance themselves.
  completeSession: (user: UserResponse) => Promise<void>
  setSession: (user: UserResponse, profileId: number | null, googleId: string) => void
  logout: () => void
}

const STORAGE_KEY = 'fitlink_google_id'

const AuthContext = createContext<AuthContextValue | null>(null)

/**
 * There's no real Google OAuth client wired up yet (that needs a real
 * Google Cloud project + client id, outside the scope of this build) - so
 * this simulates exactly the part of the flow the backend actually cares
 * about: a stable googleId that identifies "this device" across visits.
 * In production, swap getOrCreateGoogleId() for the real OAuth SDK's
 * returned id token subject - nothing else in this file or the backend
 * needs to change, since the backend only ever sees a googleId string
 * either way.
 */
function getOrCreateGoogleId(): string {
  let id = localStorage.getItem(STORAGE_KEY)
  if (!id) {
    id = `dev-${crypto.randomUUID()}`
    localStorage.setItem(STORAGE_KEY, id)
  }
  return id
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
    googleId: null,
    loading: true,
  })

  async function loginOrCheckSession(): Promise<UserResponse | null> {
    const googleId = getOrCreateGoogleId()
    try {
      const user = await authApi.login({ googleId })
      const profileId = await resolveProfileId(user)
      setState({ user, profileId, googleId, loading: false })
      return user
    } catch (err) {
      // 404 = no account yet for this googleId - that's expected for a
      // brand new device, not an error to surface to the user.
      if (err instanceof ApiError && err.status === 404) {
        setState({ user: null, profileId: null, googleId, loading: false })
        return null
      }
      throw err
    }
  }

  function setSession(user: UserResponse, profileId: number | null, googleId: string) {
    setState({ user, profileId, googleId, loading: false })
  }

  // Used by Login.tsx (both Google retry and password login) and every
  // Register*.tsx page - resolves the role-specific profileId then stores
  // the session, so callers never need to know HOW that resolution works
  // per role.
  async function completeSession(user: UserResponse) {
    const profileId = await resolveProfileId(user)
    setState({ user, profileId, googleId: state.googleId, loading: false })
  }

  function logout() {
    localStorage.removeItem(STORAGE_KEY)
    setState({ user: null, profileId: null, googleId: null, loading: false })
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
