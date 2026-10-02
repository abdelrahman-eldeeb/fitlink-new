import { useCallback, useRef, useState } from 'react'
import { coachesApi } from '../api/coaches'
import { gymsApi } from '../api/gyms'

/**
 * The pictures behind a coach's or a gym's name, for screens whose records
 * carry only the id (a package, a membership, an inquiry, a report).
 *
 * Each coach and gym is looked up once through the same public profile reads
 * Explore and My Bookings use. A failed lookup (a provider no longer on
 * FitLink) is remembered as null, so the card stays on its fallback picture
 * instead of asking again.
 */
export function useProviderImages() {
  const [coachPhoto, setCoachPhoto] = useState<Record<number, string | null>>({})
  const [gymCover, setGymCover] = useState<Record<number, string | null>>({})
  const askedCoaches = useRef(new Set<number>())
  const askedGyms = useRef(new Set<number>())

  const loadCoaches = useCallback(async (ids: (number | null | undefined)[]) => {
    const missing = [...new Set(ids.filter((i): i is number => i != null))].filter(id => !askedCoaches.current.has(id))
    if (missing.length === 0) return
    missing.forEach(id => askedCoaches.current.add(id))
    const found = await Promise.all(missing.map(id => coachesApi.getById(id).catch(() => null)))
    setCoachPhoto(prev => ({ ...prev, ...Object.fromEntries(missing.map((id, i) => [id, found[i]?.photoImage ?? null])) }))
  }, [])

  const loadGyms = useCallback(async (ids: (number | null | undefined)[]) => {
    const missing = [...new Set(ids.filter((i): i is number => i != null))].filter(id => !askedGyms.current.has(id))
    if (missing.length === 0) return
    missing.forEach(id => askedGyms.current.add(id))
    const found = await Promise.all(missing.map(id => gymsApi.getById(id).catch(() => null)))
    setGymCover(prev => ({ ...prev, ...Object.fromEntries(missing.map((id, i) => [id, found[i]?.coverImage ?? null])) }))
  }, [])

  return { coachPhoto, gymCover, loadCoaches, loadGyms }
}
