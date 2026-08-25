import { useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router-dom'
import { CheckCircle2, XCircle, Clock, ShieldAlert, Ban } from 'lucide-react'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { qrApi } from '../../api/qr'
import { useAuth } from '../../context/AuthContext'
import type { QrVerifyResponse, QrVerifyStatus } from '../../types'

/**
 * Where a scanned QR lands.
 *
 * The camera opens `/qr/<token>`, this page reads the token out of the path and
 * POSTs it — the server never sees it in a request line, so it stays out of
 * access logs and Referer headers even though a URL is what got scanned.
 *
 * The token is dropped from the URL bar immediately for the same reason: a
 * credential sitting in browser history on a shared gym tablet is a credential
 * the next person can replay.
 */

const PRESENTATION: Record<QrVerifyStatus, {
  icon: typeof CheckCircle2; tone: string; ring: string; title: string
}> = {
  VALID:            { icon: CheckCircle2, tone: 'text-emerald-700', ring: 'bg-emerald-50 border-emerald-200', title: 'Verified' },
  EXPIRED:          { icon: Clock,        tone: 'text-amber-700',   ring: 'bg-amber-50 border-amber-200',     title: 'QR CODE EXPIRED' },
  ALREADY_USED:     { icon: Ban,          tone: 'text-amber-700',   ring: 'bg-amber-50 border-amber-200',     title: 'QR CODE ALREADY USED' },
  NOT_AUTHORIZED:   { icon: ShieldAlert,  tone: 'text-red-700',     ring: 'bg-red-50 border-red-200',         title: 'QR CODE NOT AUTHORIZED' },
  INVALID:          { icon: XCircle,      tone: 'text-red-700',     ring: 'bg-red-50 border-red-200',         title: 'INVALID QR CODE' },
  TOO_MANY_ATTEMPTS:{ icon: ShieldAlert,  tone: 'text-red-700',     ring: 'bg-red-50 border-red-200',         title: 'TOO MANY ATTEMPTS' },
}

export function VerifyScan() {
  const { token } = useParams<{ token: string }>()
  const { user, loading: authLoading } = useAuth()
  const [result, setResult] = useState<QrVerifyResponse | null>(null)
  const [loading, setLoading] = useState(true)
  // A scan settles money. StrictMode double-invokes effects in development, and
  // without this guard the second call would come back ALREADY_USED and show a
  // refusal for a scan that actually succeeded.
  const submitted = useRef(false)

  // Stashed on the first render, because the token is about to be wiped from
  // the URL and the effect that submits it may not run until auth has settled.
  const [heldToken] = useState(token)

  // The token leaves the address bar immediately and unconditionally — before
  // any request, before auth resolves, before anything can go wrong. A
  // credential sitting in the history of a shared gym tablet is a credential
  // the next person can replay.
  useEffect(() => {
    if (token) window.history.replaceState(null, '', '/qr')
  }, [token])

  useEffect(() => {
    // A camera opens this in a cold tab, so the session is still being read out
    // of localStorage on the first render. Deciding here would refuse every
    // genuine scan with "not authorized" — waiting is the difference between a
    // working scanner and one that never works on the first try.
    if (authLoading) return
    if (!heldToken || submitted.current) return
    submitted.current = true

    if (!user) {
      setResult({
        status: 'NOT_AUTHORIZED',
        message: 'Sign in as the coach or gym for this booking, then scan again.',
        subjectName: null, purpose: null, amountSettled: null, pointsAwarded: null,
      })
      setLoading(false)
      return
    }

    qrApi.verify(heldToken)
      .then(setResult)
      .catch(() => setResult({
        // A throw here is the 429 — the only refusal the server sends as a real
        // error status. Everything else arrives as a 200 with a refusing body.
        status: 'TOO_MANY_ATTEMPTS',
        message: 'Too many attempts. Wait a moment and try again.',
        subjectName: null, purpose: null, amountSettled: null, pointsAwarded: null,
      }))
      .finally(() => setLoading(false))
  }, [heldToken, user, authLoading])

  if (loading || authLoading) {
    return (
      <div className="min-h-[60vh] flex flex-col items-center justify-center gap-3">
        <Spinner />
        <p className="text-sm text-ink-500">Verifying…</p>
      </div>
    )
  }

  const status = result?.status ?? 'INVALID'
  const look = PRESENTATION[status] ?? PRESENTATION.INVALID
  const Icon = look.icon

  return (
    <div className="px-5 pt-8">
      <Card className={`border ${look.ring}`}>
        <div className="flex flex-col items-center text-center py-4">
          <Icon className={`w-14 h-14 ${look.tone}`} />
          <p className={`text-lg font-bold mt-3 ${look.tone}`}>{look.title}</p>

          {status === 'VALID' ? (
            <>
              <p className="text-sm text-ink-700 mt-1">{result?.message}</p>
              {/* The minimum the person holding the scanner needs in order to
                  act: who is in front of them, and what for. No ids, no contact
                  details, no balances. */}
              {result?.subjectName && (
                <p className="text-xl font-semibold text-ink-900 mt-4">{result.subjectName}</p>
              )}
              <div className="flex flex-wrap items-center justify-center gap-2 mt-3">
                {result?.purpose && (
                  <span className="text-xs font-semibold px-2.5 py-1 rounded-pill bg-surface-tint-1 text-ink-700">
                    {result.purpose}
                  </span>
                )}
                {!!result?.amountSettled && result.amountSettled > 0 && (
                  <span className="text-xs font-semibold px-2.5 py-1 rounded-pill bg-emerald-50 text-emerald-700">
                    EGP {result.amountSettled.toFixed(2)} settled
                  </span>
                )}
                {result?.pointsAwarded && (
                  <span className="text-xs font-semibold px-2.5 py-1 rounded-pill bg-surface-tint-1 text-brand">
                    {result.pointsAwarded}
                  </span>
                )}
              </div>
            </>
          ) : (
            /* Refusals say nothing about why beyond the four fixed messages.
               Distinguishing "never existed" from "not yours" would hand an
               attacker a way to test guesses. */
            <p className="text-sm text-ink-500 mt-2 max-w-xs">{result?.message}</p>
          )}
        </div>
      </Card>
    </div>
  )
}
