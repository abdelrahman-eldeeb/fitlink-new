import { useEffect } from 'react'
import { useAuth } from './AuthContext'
import { startLiveEvents, stopLiveEvents } from '../lib/liveEvents'

/**
 * Keeps the live event stream open while someone is signed in and not
 * suspended (a suspended account's session reaches nothing it would carry),
 * and closes it on sign-out or when the account changes.
 */
export function LiveEventsProvider({ children }: { children: React.ReactNode }) {
  const { user, suspended } = useAuth()
  const userId = suspended ? null : user?.id ?? null

  useEffect(() => {
    if (!userId) return
    startLiveEvents()
    return () => stopLiveEvents()
  }, [userId])

  return <>{children}</>
}
