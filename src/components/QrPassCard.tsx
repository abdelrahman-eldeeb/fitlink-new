import { useCallback, useEffect, useRef, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { RefreshCw, ShieldCheck } from 'lucide-react'
import { api } from '../api/client'
import { Spinner } from './Spinner'
import { useFormat } from '../lib/format'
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
 *
 * `onError` hears a refused draw or image — the screen holding the card decides
 * what a refusal means (a client in debt is refused both).
 */
export function QrPassCard({ pass, onRefresh, caption, onError }: {
  pass: MyQrResponse
  onRefresh?: () => Promise<MyQrResponse>
  caption?: string
  onError?: (err: unknown) => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [current, setCurrent] = useState(pass)
  const [remaining, setRemaining] = useState(pass.secondsRemaining)
  const [refreshing, setRefreshing] = useState(false)
  const refreshRef = useRef(onRefresh)
  refreshRef.current = onRefresh
  const errorRef = useRef(onError)
  errorRef.current = onError
  const remainingRef = useRef(remaining)
  remainingRef.current = remaining
  // One draw at a time. A ref, not the `refreshing` state: two calls in the same
  // tick both read the state before either render commits, and each draw
  // revokes the other's code.
  const inFlight = useRef(false)
  // After a failed draw, the countdown waits this long before asking again, so
  // a pass that can't be drawn isn't asked for every second.
  const retryAt = useRef(0)

  useEffect(() => {
    setCurrent(pass)
    setRemaining(pass.secondsRemaining)
  }, [pass])

  const refresh = useCallback(async () => {
    if (!refreshRef.current || inFlight.current) return
    inFlight.current = true
    setRefreshing(true)
    try {
      const next = await refreshRef.current()
      setCurrent(next)
      setRemaining(next.secondsRemaining)
    } catch (err) {
      // The code on screen stays until it runs out; "New code" still works.
      retryAt.current = Date.now() + 5000
      errorRef.current?.(err)
    } finally {
      inFlight.current = false
      setRefreshing(false)
    }
  }, [])

  useEffect(() => {
    const tick = setInterval(() => {
      // Rotate a little before zero, so the client is never holding a code
      // that has already died between the tick and the scanner's camera.
      // Decided here and not inside the state updater below: an updater must
      // stay pure — React runs it twice under StrictMode — and a draw started
      // from inside one went out twice, each revoking the other.
      if (remainingRef.current <= 5 && refreshRef.current && Date.now() >= retryAt.current) {
        void refresh()
      }
      setRemaining(r => Math.max(0, r - 1))
    }, 1000)
    return () => clearInterval(tick)
  }, [refresh])

  const dead = remaining <= 0 && !refreshRef.current
  // Fetched, not put in <img src>. The image needs the bearer token, which
  // travels in a header a browser never adds to an <img> request — the old src
  // answered 401 and no QR ever drew. Fetching also tells the server which
  // device session is asking, and a rotating pass is drawn for no other.
  const [imageSrc, setImageSrc] = useState<string | null>(null)
  useEffect(() => {
    let objectUrl: string | null = null
    let cancelled = false
    api.blob(`${current.imageUrl}?size=320`)
      .then(blob => {
        if (cancelled) return
        objectUrl = URL.createObjectURL(blob)
        setImageSrc(objectUrl)
      })
      .catch(err => {
        if (cancelled) return
        setImageSrc(null)
        errorRef.current?.(err)
      })
    return () => {
      cancelled = true
      if (objectUrl) URL.revokeObjectURL(objectUrl)
    }
  }, [current.imageUrl])

  return (
    <div className="flex flex-col items-center">
      <div className="relative rounded-card bg-white p-4 shadow-sm border border-ink-100">
        {/* Keyed on publicId so a rotated pass swaps the <img> rather than
            letting the browser reuse the cached bytes of the dead one. */}
        {imageSrc ? (
        <img
          key={current.publicId}
          src={imageSrc}
          alt={t('qrPass.alt')}
          width={320}
          height={320}
          className={`w-[240px] h-[240px] transition-opacity ${dead ? 'opacity-20' : refreshing ? 'opacity-40' : 'opacity-100'}`}
        />
        ) : <div className="w-[240px] h-[240px]" aria-hidden />}
        {(refreshing || dead) && (
          <div className="absolute inset-0 flex items-center justify-center">
            {refreshing ? <Spinner /> : (
              <span className="text-xs font-semibold text-ink-500 bg-surface px-3 py-1.5 rounded-pill">
                {t('qrPass.expired')}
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
          {/* A rotating entry pass counts down in seconds. A session or class
              code lives until that session or class ends — possibly days — so
              it says when, not how many seconds. */}
          {onRefresh
            ? (remaining > 0
                ? <Trans
                    i18nKey="qrPass.validFor"
                    values={{ seconds: remaining }}
                    components={{ 1: <span className="font-semibold text-ink-900 tabular-nums" /> }}
                  />
                : t('qrPass.refreshing'))
            : dead
              ? t('qrPass.expired')
              : <Trans
                  i18nKey="qrPass.validUntil"
                  values={{
                    when: `${fmt.date(current.expiresAt, { weekday: 'short', month: 'short', day: 'numeric' })}, ${fmt.time(current.expiresAt, { hour: '2-digit', minute: '2-digit' })}`,
                  }}
                  components={{ 1: <span className="font-semibold text-ink-900" /> }}
                />}
        </span>
      </div>

      {onRefresh && (
        <button
          type="button"
          onClick={() => void refresh()}
          disabled={refreshing}
          className="mt-0.5 py-2 inline-flex items-center gap-1.5 text-xs font-semibold text-brand disabled:opacity-50"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? 'animate-spin' : ''}`} />
          {t('qrPass.newCode')}
        </button>
      )}

      {/* Says the true thing rather than the reassuring one. */}
      <p className="text-[11px] text-ink-500 mt-3 text-center max-w-[260px]">
        {t(onRefresh ? 'qrPass.screenshotNote' : 'qrPass.singleUseNote')}
      </p>
    </div>
  )
}
