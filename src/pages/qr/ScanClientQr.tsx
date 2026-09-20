import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  Ban, CameraOff, CheckCircle2, Clock, Flashlight, FlashlightOff, ShieldAlert, WifiOff, XCircle,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { useBack } from '../../components/BackButton'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { qrApi } from '../../api/qr'
import { ApiError } from '../../api/client'
import { useFormat } from '../../lib/format'
import { isRedemptionPayload } from '../../lib/qrPayload'
import { createQrReader, QrReaderError, type QrReaderSession } from '../../lib/qrReader'
import type { QrVerifyResponse } from '../../types'

/**
 * Scan Client QR — the only place a client's code is redeemed.
 *
 * The camera runs inside the app, signed in as this coach or gym. What it reads
 * is sent to the server as-is and the server decides everything: whether the
 * code is real, live and unused, and whether *this* account has any claim on
 * what it is for. Nothing on this screen says "success" until the server has.
 *
 * Camera lifecycle, because every part of it has bitten a scanner somewhere:
 * - asked for only when this screen opens, never at sign-in;
 * - stopped the moment a code is read (one read, one request), when the tab
 *   is hidden, and when the screen is left;
 * - a camera that goes away on its own (permission revoked in Settings,
 *   another app took it) drops to "camera unavailable" with a retry.
 *
 * Opening the camera and decoding frames is lib/qrReader.ts's job, behind an
 * interface, so a native reader can replace the web one in a store build
 * without this screen changing.
 */

type Outcome =
  | 'VALID' | 'EXPIRED' | 'ALREADY_USED' | 'INVALID' | 'NOT_AUTHORIZED'
  | 'CLIENT_IN_DEBT' | 'SUSPENDED_PASSES_ONLY' | 'SCANNER_DISABLED'
  | 'TOO_MANY_ATTEMPTS' | 'FORBIDDEN' | 'NETWORK'

type Phase =
  | { kind: 'starting' }
  | { kind: 'scanning' }
  | { kind: 'verifying' }
  | { kind: 'result'; outcome: Outcome; response?: QrVerifyResponse }
  | { kind: 'denied' }
  | { kind: 'unavailable' }

const LOOK: Record<Outcome, { icon: typeof CheckCircle2; tone: string; ring: string }> = {
  VALID:             { icon: CheckCircle2, tone: 'text-emerald-700', ring: 'border-emerald-200 !bg-emerald-50' },
  EXPIRED:           { icon: Clock,        tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
  ALREADY_USED:      { icon: Ban,          tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
  INVALID:           { icon: XCircle,      tone: 'text-red-700',     ring: 'border-red-200 !bg-red-50' },
  NOT_AUTHORIZED:    { icon: ShieldAlert,  tone: 'text-red-700',     ring: 'border-red-200 !bg-red-50' },
  // The code is real and for this desk; the client owes FitLink money and has
  // to pay it in their app first. Nothing was used — they can be scanned again.
  CLIENT_IN_DEBT:    { icon: Ban,          tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
  // This account is suspended: only existing package (coach) or membership
  // (gym) passes redeem, and with none left nothing does. The code is untouched.
  SUSPENDED_PASSES_ONLY: { icon: Ban,      tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
  SCANNER_DISABLED:  { icon: Ban,          tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
  TOO_MANY_ATTEMPTS: { icon: ShieldAlert,  tone: 'text-red-700',     ring: 'border-red-200 !bg-red-50' },
  FORBIDDEN:         { icon: ShieldAlert,  tone: 'text-red-700',     ring: 'border-red-200 !bg-red-50' },
  NETWORK:           { icon: WifiOff,      tone: 'text-amber-700',   ring: 'border-amber-200 !bg-amber-50' },
}

export function ScanClientQr({ home }: { home: string }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  // Done leaves the way Back does. It used to push Home, so Back from that Home
  // reopened the scanner and its camera.
  const back = useBack(home)

  const [phase, setPhase] = useState<Phase>({ kind: 'starting' })
  const [torchSupported, setTorchSupported] = useState(false)
  const [torchOn, setTorchOn] = useState(false)

  const videoRef = useRef<HTMLVideoElement>(null)
  const readerRef = useRef(createQrReader())
  const sessionRef = useRef<QrReaderSession | null>(null)
  // One read, one request. The reader stops itself on a read, but a ref here
  // as well means no reader implementation can make this screen post twice —
  // the second post would come back "already used" over the real success.
  const readRef = useRef(false)
  const mountedRef = useRef(true)
  // Bumped by every start and stop, so a camera that finishes opening after
  // the screen moved on is closed instead of resurrected.
  const generationRef = useRef(0)
  // Set when the camera was held back or stopped because the tab was hidden.
  const pausedRef = useRef(false)

  const stopCamera = useCallback(() => {
    generationRef.current += 1
    sessionRef.current?.stop()
    sessionRef.current = null
    setTorchOn(false)
    setTorchSupported(false)
  }, [])

  const verify = useCallback(async (payload: string) => {
    setPhase({ kind: 'verifying' })
    try {
      const response = await qrApi.verify(payload)
      if (!mountedRef.current) return
      const known: Outcome[] = ['VALID', 'EXPIRED', 'ALREADY_USED', 'INVALID', 'NOT_AUTHORIZED', 'CLIENT_IN_DEBT',
        'SUSPENDED_PASSES_ONLY', 'SCANNER_DISABLED', 'TOO_MANY_ATTEMPTS']
      const outcome = known.includes(response.status as Outcome) ? response.status as Outcome : 'INVALID'
      setPhase({ kind: 'result', outcome, response })
    } catch (err) {
      if (!mountedRef.current) return
      // A 401 has already signed this device out app-wide (api/client.ts).
      const outcome: Outcome =
        err instanceof ApiError && err.status === 403 ? 'FORBIDDEN'
        : err instanceof ApiError && err.status === 429 ? 'TOO_MANY_ATTEMPTS'
        : 'NETWORK'
      setPhase({ kind: 'result', outcome })
    }
  }, [])

  const onRead = useCallback((text: string) => {
    if (readRef.current) return
    readRef.current = true
    stopCamera()
    // A menu or Wi-Fi QR is refused here, without a request: nothing about a
    // FitLink code is being tested, so there is nothing for the server to judge.
    if (!isRedemptionPayload(text)) {
      setPhase({ kind: 'result', outcome: 'INVALID' })
      return
    }
    void verify(text.trim())
  }, [stopCamera, verify])

  const startCamera = useCallback(async () => {
    stopCamera()
    const generation = generationRef.current
    readRef.current = false
    setPhase({ kind: 'starting' })
    // Opened in a tab that is already hidden: no visibilitychange will fire to
    // pause it, so don't start — the listener below starts it when shown.
    if (document.hidden) {
      pausedRef.current = true
      return
    }
    // The <video> mounts with the 'starting' phase; give React a few frames
    // to commit it when coming back from a result card.
    for (let i = 0; i < 10 && !videoRef.current; i++) {
      await new Promise(resolve => requestAnimationFrame(resolve))
    }
    const video = videoRef.current
    if (!video || generation !== generationRef.current || !mountedRef.current) return

    try {
      const session = await readerRef.current.start({
        video,
        onRead: text => { if (generation === generationRef.current) onRead(text) },
        onLost: () => {
          if (generation !== generationRef.current) return
          stopCamera()
          setPhase({ kind: 'unavailable' })
        },
      })
      if (generation !== generationRef.current || !mountedRef.current) {
        session.stop()
        return
      }
      sessionRef.current = session
      setTorchSupported(session.torchSupported)
      // A read can land before start() resolves; don't cover its result.
      if (!readRef.current) setPhase({ kind: 'scanning' })
    } catch (err) {
      if (generation !== generationRef.current || !mountedRef.current) return
      setPhase({ kind: err instanceof QrReaderError && err.reason === 'denied' ? 'denied' : 'unavailable' })
    }
  }, [stopCamera, onRead])

  // Open the camera with the screen; close it with the screen.
  useEffect(() => {
    mountedRef.current = true
    void startCamera()
    return () => {
      mountedRef.current = false
      stopCamera()
    }
  }, [startCamera, stopCamera])

  // A hidden tab keeps no camera. Coming back resumes only if it was scanning —
  // a result on screen stays on screen.
  const phaseRef = useRef(phase)
  phaseRef.current = phase
  useEffect(() => {
    const onVisibility = () => {
      const kind = phaseRef.current.kind
      if (document.hidden) {
        if (kind === 'scanning' || kind === 'starting') {
          pausedRef.current = true
          stopCamera()
        }
      } else if (pausedRef.current) {
        pausedRef.current = false
        void startCamera()
      }
    }
    document.addEventListener('visibilitychange', onVisibility)
    return () => document.removeEventListener('visibilitychange', onVisibility)
  }, [startCamera, stopCamera])

  const toggleTorch = async () => {
    const session = sessionRef.current
    if (!session) return
    const next = !torchOn
    try {
      await session.setTorch(next)
      setTorchOn(next)
    } catch {
      setTorchSupported(false)
    }
  }

  const cameraLive = phase.kind === 'starting' || phase.kind === 'scanning'

  return (
    <div className="pb-6">
      <TopHeader title={t('scanner.title')} />

      <div className="px-5">
        {/* The camera. Kept mounted while it may be needed so the <video>
            element exists when the stream arrives. */}
        {cameraLive && (
          <div className="relative w-full aspect-square rounded-card overflow-hidden bg-black">
            <video
              ref={videoRef}
              className="absolute inset-0 w-full h-full object-cover"
              autoPlay muted playsInline
              aria-label={t('scanner.cameraLabel')}
            />
            {/* Scanning frame: four corners, not a box, so the code stays
                visible edge to edge. */}
            <div className="absolute inset-[18%] pointer-events-none" aria-hidden>
              {['top-0 start-0 border-t-4 border-s-4 rounded-ss-2xl',
                'top-0 end-0 border-t-4 border-e-4 rounded-se-2xl',
                'bottom-0 start-0 border-b-4 border-s-4 rounded-es-2xl',
                'bottom-0 end-0 border-b-4 border-e-4 rounded-ee-2xl'].map(c => (
                <span key={c} className={`absolute w-10 h-10 border-white ${c}`} />
              ))}
            </div>
            {phase.kind === 'starting' && (
              <div className="absolute inset-0 flex flex-col items-center justify-center gap-3 bg-black/60">
                <Spinner />
                <p className="text-sm text-white">{t('scanner.starting')}</p>
              </div>
            )}
            {torchSupported && phase.kind === 'scanning' && (
              <button
                type="button"
                onClick={() => void toggleTorch()}
                aria-pressed={torchOn}
                aria-label={t(torchOn ? 'scanner.torchOff' : 'scanner.torchOn')}
                className="absolute bottom-3 end-3 w-11 h-11 rounded-full bg-black/60 text-white flex items-center justify-center"
              >
                {torchOn ? <FlashlightOff className="w-5 h-5" /> : <Flashlight className="w-5 h-5" />}
              </button>
            )}
          </div>
        )}

        {cameraLive && (
          <div className="text-center mt-4" role="status" aria-live="polite">
            <p className="text-sm font-semibold text-ink-900">{t('scanner.align')}</p>
            <p className="text-xs text-ink-500 mt-1">{t('scanner.lowLightHint')}</p>
          </div>
        )}

        {phase.kind === 'verifying' && (
          <Card className="mt-2">
            <div className="flex flex-col items-center justify-center gap-3 py-10" role="status" aria-live="polite">
              <Spinner />
              <p className="text-sm font-semibold text-ink-900">{t('scanner.verifying')}</p>
            </div>
          </Card>
        )}

        {(phase.kind === 'denied' || phase.kind === 'unavailable') && (
          <Card className="mt-2">
            <div className="flex flex-col items-center text-center py-6" role="alert">
              <CameraOff className="w-12 h-12 text-ink-400" />
              <p className="text-lg font-bold text-ink-900 mt-3">
                {t(phase.kind === 'denied' ? 'scanner.denied.title' : 'scanner.unavailable.title')}
              </p>
              <p className="text-sm text-ink-500 mt-1 max-w-xs">
                {t(phase.kind === 'denied' ? 'scanner.denied.body' : 'scanner.unavailable.body')}
              </p>
              <Button className="mt-5 h-11 px-6" onClick={() => void startCamera()}>
                {t('common.tryAgain')}
              </Button>
            </div>
          </Card>
        )}

        {phase.kind === 'result' && (
          <ResultCard
            outcome={phase.outcome}
            response={phase.response}
            onScanAgain={() => void startCamera()}
            onDone={back}
            time={(iso: string) => fmt.time(iso, { hour: '2-digit', minute: '2-digit' })}
            money={fmt.egp}
          />
        )}
      </div>
    </div>
  )
}

function ResultCard({ outcome, response, onScanAgain, onDone, time, money }: {
  outcome: Outcome
  response?: QrVerifyResponse
  onScanAgain: () => void
  onDone: () => void
  time: (iso: string) => string
  money: (amount: number) => string
}) {
  const { t } = useTranslation()
  const look = LOOK[outcome]
  const Icon = look.icon
  const valid = outcome === 'VALID' && response
  // The server words points in English ("+10 points"); only the number is
  // taken, so the line reads in the viewer's language.
  const points = valid && response.pointsAwarded
    ? Number(/\d+/.exec(response.pointsAwarded)?.[0] ?? 0) : 0

  return (
    <Card className={`mt-2 border ${look.ring}`}>
      <div className="flex flex-col items-center text-center py-4" role={valid ? 'status' : 'alert'} aria-live="assertive">
        <Icon className={`w-14 h-14 ${look.tone}`} />
        <p className={`text-lg font-bold mt-3 ${look.tone}`}>{t(`scanner.result.${outcome}.title`)}</p>

        {valid ? (
          /* The minimum the person at the desk needs to act on: who, what for,
             when. No ids, no contact details, no balances. */
          <dl className="w-full mt-4 space-y-2 text-sm">
            {response.subjectName && (
              <Row label={t('scanner.result.client')} value={response.subjectName} strong />
            )}
            {response.purpose && (
              <Row label={t('scanner.result.for')} value={t(`scanner.purpose.${response.purpose}`)} />
            )}
            <Row label={t('scanner.result.status')} value={t('scanner.result.redeemed')} />
            {response.redeemedAt && (
              <Row label={t('scanner.result.time')} value={time(response.redeemedAt)} />
            )}
            {!!response.amountSettled && response.amountSettled > 0 && (
              <Row label={t('scanner.result.settled')} value={money(response.amountSettled)} />
            )}
            {points > 0 && (
              <Row label={t('scanner.result.points')} value={t('scanner.result.pointsValue', { count: points })} />
            )}
          </dl>
        ) : (
          <p className="text-sm text-ink-700 mt-1 max-w-xs">{t(`scanner.result.${outcome}.body`)}</p>
        )}

        <div className="w-full flex flex-col gap-2 mt-6">
          {outcome !== 'FORBIDDEN' && (
            <Button fullWidth className="h-12" onClick={onScanAgain}>
              {t(valid ? 'scanner.scanNext' : 'scanner.scanAgain')}
            </Button>
          )}
          <Button fullWidth variant="ghost" className="h-11" onClick={onDone}>
            {t('scanner.done')}
          </Button>
        </div>
      </div>
    </Card>
  )
}

function Row({ label, value, strong }: { label: string; value: string; strong?: boolean }) {
  return (
    <div className="flex items-baseline justify-between gap-3 border-b border-ink-100 last:border-0 pb-2">
      <dt className="text-ink-500">{label}</dt>
      <dd className={`text-end ${strong ? 'font-semibold text-ink-900' : 'text-ink-700'}`}>{value}</dd>
    </div>
  )
}
