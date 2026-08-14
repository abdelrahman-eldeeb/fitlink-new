import { useEffect, useRef, useState } from 'react'
import type { Dispatch, SetStateAction } from 'react'
import { ApiError } from '../api/client'

export interface Section<T> {
  data: T
  loading: boolean
  error: string | null
  reload: () => void
  /** For optimistic updates after a mutation, so a section can refresh itself
   *  without a round trip. */
  setData: Dispatch<SetStateAction<T>>
}

/**
 * One independently-loading region of a page.
 *
 * Pages here used to open with a single `Promise.all([...])` covering every
 * endpoint the screen touches, behind one `loading` flag. That has two costs:
 * the page shows nothing until the *slowest* call lands, and `Promise.all`
 * rejects as a unit, so one dead endpoint blanks sections that had their data
 * ready. Giving each region its own request fixes both — regions appear as they
 * arrive, and a failure is contained to the region that owns it.
 *
 * `load` returning null means the input it needs isn't there (no profileId, no
 * route param). That is a settled state, not a pending one — see the effect —
 * so the section stops loading and shows its empty content instead.
 *
 * Pair with <SectionBody> to render the loading/error/content triad.
 */
export function useSection<T>(
  load: () => Promise<T> | null,
  deps: unknown[],
  initial: T,
  failureMessage: string,
): Section<T> {
  const [data, setData] = useState<T>(initial)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  // Held in a ref so an inline arrow doesn't re-fire the effect every render —
  // `deps` stays the honest dependency list, exactly like useEffect's.
  const loadRef = useRef(load)
  loadRef.current = load

  useEffect(() => {
    const promise = loadRef.current()
    /*
     * Nothing to wait for.
     *
     * `load` returns null when the input it needs is missing — no profileId, no
     * route param. This used to leave the section in its loading state, on the
     * theory that the input was still on its way; it isn't. ProtectedRoute
     * already holds the whole page back until the session has resolved, so by
     * the time a page renders, a missing profileId is missing for good.
     *
     * Staying "loading" therefore meant a skeleton that never resolved. The
     * section is not loading — it has no data — so it falls through to its
     * content, which is where the empty state lives.
     */
    if (!promise) {
      setLoading(false)
      return
    }

    let cancelled = false
    setLoading(true)
    setError(null)
    promise
      .then(value => { if (!cancelled) setData(value) })
      .catch(err => {
        if (!cancelled) setError(err instanceof ApiError ? err.message : failureMessage)
      })
      .finally(() => { if (!cancelled) setLoading(false) })

    // Guards against a stale response from a superseded request overwriting a
    // newer one (switching period on the revenue pages, say).
    return () => { cancelled = true }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, reloadKey])

  return { data, loading, error, reload: () => setReloadKey(k => k + 1), setData }
}
