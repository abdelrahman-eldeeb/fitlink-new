import { useEffect, useSyncExternalStore } from 'react'
import {
  createLocationStore, isSettled, queryPoint, REFRESH_EVERY_MS,
  type LocationState, type PermissionsLike,
} from './location'

/* One store for the whole app, so Home and Explore share a single fix and a
   single request — opening Explore after Home asks the GPS nothing new. */
const store = createLocationStore({
  geolocation: typeof navigator !== 'undefined' && 'geolocation' in navigator ? navigator.geolocation : null,
  permissions: typeof navigator !== 'undefined' && navigator.permissions
    ? (navigator.permissions as unknown as PermissionsLike)
    : null,
  now: () => Date.now(),
})

export interface CurrentLocation extends LocationState {
  /** The position as sent to the server (~100 m), or null. */
  point: { latitude: number; longitude: number } | null
  /** A stable key for `point` — use it as an effect dependency. */
  pointKey: string
  /** Fetch now (see isSettled), or hold the skeleton a moment for a position. */
  settled: boolean
  /** The client's own "Use my location" tap — may re-ask after a refusal. */
  retry: () => void
}

/**
 * The client's current position, for a screen that shows nearby results.
 * Mounting it asks for a position (the browser's prompt, the first time);
 * while mounted it refreshes when the app returns to the foreground and every
 * REFRESH_EVERY_MS while visible. Unmounting stops all of that.
 */
export function useCurrentLocation(): CurrentLocation {
  const state = useSyncExternalStore(store.subscribe, store.getState)

  useEffect(() => {
    store.refresh()
    const onVisible = () => { if (document.visibilityState === 'visible') store.refresh() }
    document.addEventListener('visibilitychange', onVisible)
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') store.refresh()
    }, REFRESH_EVERY_MS)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.clearInterval(timer)
    }
  }, [])

  const point = queryPoint(state)
  return {
    ...state,
    point,
    pointKey: point ? `${point.latitude},${point.longitude}` : '',
    settled: isSettled(state),
    retry: () => store.refresh({ force: true }),
  }
}
