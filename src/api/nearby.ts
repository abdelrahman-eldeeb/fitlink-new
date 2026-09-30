import type { NearbyParams } from '../types'

/** Adds the location dimension to a discovery query — gym search, coach search
 *  and coach recommendations all take it the same way. */
export function setNearby(q: URLSearchParams, near: NearbyParams | null | undefined) {
  if (!near) return
  q.set('latitude', String(near.latitude))
  q.set('longitude', String(near.longitude))
  if (near.radiusKm != null) q.set('radiusKm', String(near.radiusKm))
  if (near.sort) q.set('sort', near.sort)
}
