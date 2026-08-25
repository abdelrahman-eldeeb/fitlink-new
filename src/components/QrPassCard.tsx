import { useCallback, useEffect, useRef, useState } from 'react'
import { RefreshCw, ShieldCheck } from 'lucide-react'
import { API_BASE_URL } from '../api/client'
import { Spinner } from './Spinner'
import type { MyQrResponse } from '../types'

/**
 * A live QR pass, with the countdown that makes it worth having.
 *
 * The visible timer is not decoration. It is the security property, shown to
 * the person holding the phone: this code stops working in N seconds, so
 * sending a screenshot to a friend accomplishes nothing. The pass refreshes
 * itself a few seconds before expiry, and each refresh revokes the one before
 * it, so exactly one code works at a time and it is the one on screen.
 *
 * `onRefresh` is what mints a replacement. A card with no `onRefresh` (a
 * settlement code, which lives for fifteen minutes and is not rotated) simply
 * counts down and then asks the holder to reopen it.
 */
export function QrPassCard({ pass, onRefresh, caption }: {
  pass: MyQrResponse
  onRefresh?: () => Promise<MyQrResponse>
  caption?: string
}) {
  const [current, setCurrent] = useState(pass)
  const [remaining, setRemaining] = useState(pass.secondsRemaining)
  const [refreshing, setRefreshing] = useState(false)
  const refreshRef = useRef(onRefresh)
  refreshRef.current = onRefresh

  useEffect(() => {
    setCurrent(pass)
    setRemaining(pass.secondsRemaining)
  }, [pass])

  const refresh = useCallback(async () => {
    if (!refreshRef.current || refreshing) return
    setRefreshing(true)
    try {
      const next = await refreshRef.current()
      setCurrent(next)
      setRemaining(next.secondsRemaining)
    } finally {
      setRefreshing(false)
    }
  }, [refreshing])

  useEffect(() => {
    const tick = setInterval(() => {
      setRemaining((r) => {
        // Rotate a little before zero, so the client is never holding a code
        // that has already died between the tick and the scanner's camera.
        if (r <= 5 && refreshRef.current) { void refresh(); return r }
        return Math.max(0, r - 1)
      })
    }, 1000)
    return () => clearInterval(tick)
  }, [refresh])

  const dead = remaining <= 0 && !refreshRef.current
  const imageSrc = `${API_BASE_URL}${current.imageUrl}?size=320`

  return (
    <div className="flex flex-col items-center">
      <div className="relative rounded-card bg-white p-4 shadow-sm border border-ink-100">
        {/* Keyed on publicId so a rotated pass swaps the <img> rather than
            letting the browser reuse the cached bytes of the dead one. */}
        <img
          key={current.publicId}
          src={imageSrc}
          alt="Your QR code"
          width={320}
          height={320}
          className={`w-[240px] h-[240px] transition-opacity ${dead ? 'opacity-20' : refreshing ? 'opacity-40' : 'opacity-100'}`}
        />
        {(refreshing || dead) && (
          <div className="absolute inset-0 flex items-center justify-center">
            {refreshing ? <Spinner /> : (
              <span className="text-xs font-semibold text-ink-500 bg-surface px-3 py-1.5 rounded-pill">
                Expired
              </span>
            )}
          </div>
        )}
      </div>

      <p className="text-sm font-semibold text-ink-900 mt-3">{current.subjectLabel}</p>
      {caption && <p className="text-xs text-ink-500 mt-0.5">{caption}</p>}

      <div className="flex items-center gap-1.5 mt-3">
        <ShieldCheck className="w-3.5 h-3.5 text-brand" />
        <span className="text-xs text-ink-500">
          {remaining > 0
            ? <>Valid for <span className="font-semibold text-ink-900 tabular-nums">{remaining}s</span> · single use</>
            : 'Refreshing…'}
        </span>
      </div>

      {onRefresh && (
        <button
          type="button"
          onClick={() => void refresh()}
          disabled={refreshing}
          className="mt-2 inline-flex items-center gap-1.5 text-xs font-semibold text-brand disabled:opacity-50"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? 'animate-spin' : ''}`} />
          New code
        </button>
      )}

      {/* Says the true thing rather than the reassuring one. */}
      <p className="text-[11px] text-ink-400 mt-3 text-center max-w-[260px]">
        A screenshot of this will not work — each code is single-use and expires
        in seconds.
      </p>
    </div>
  )
}
