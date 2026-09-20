import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Ban, QrCode } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button, buttonClass } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import { SuspensionAppeal, SuspensionReasonCard } from '../../components/SuspensionAppeal'
import { SuspendedGymPackageSessions } from './SuspendedGymPackageSessions'
import type { AccountStatusResponse } from '../../types'

/**
 * Everything a suspended coach or gym sees (owner decision 2026-09-19).
 *
 * <p>The account keeps the QR scanner and nothing else, so this is the whole
 * app for them: why, since and until when, an appeal to admin (owner decision
 * 2026-09-20), sign out, and "Scan client pass" — offered
 * only while the server says a client still has a live package (coach) or
 * membership (gym). No tabs and no layout: the coach and gym layouts load
 * bookings and more on mount, and every one of those calls would be refused.
 * The only calls made from here are the account status, the scan and sign-out,
 * which is what the server allows (SuspendedAccountAccess) — and, for a gym,
 * assigning package sessions waiting for a coach (SuspendedGymPackageSessions).
 *
 * <p>Reinstated in the meantime, the status says so and the app reloads into
 * the normal home screen.
 */
export function SuspendedStaffHome() {
  const { t } = useTranslation()
  const { user, logout } = useAuth()
  const [status, setStatus] = useState<AccountStatusResponse | null>(null)
  const [failed, setFailed] = useState(false)

  const isGym = user?.role === 'GYM_MANAGER'
  const home = isGym ? '/gym/home' : '/coach/home'

  const load = useCallback(() => {
    setFailed(false)
    authApi.accountStatus()
      .then(s => {
        // A full reload rather than a state change: the app's own router has
        // been idle underneath this one and knows nothing of where it went.
        if (!s.suspended) window.location.replace(home)
        else setStatus(s)
      })
      .catch(() => setFailed(true))
  }, [home])

  useEffect(() => { load() }, [load])

  const until = status?.suspendedUntil ?? user?.suspendedUntil ?? null
  const reason = status?.reason ?? user?.suspensionReason ?? null

  return (
    <div className="app-shell flex flex-col items-center justify-[safe_center] text-center px-8 overflow-y-auto py-10">
      <div className="w-20 h-20 rounded-full bg-red-50 flex items-center justify-center mb-6 flex-shrink-0">
        <Ban className="w-10 h-10 text-red-600" />
      </div>
      <h1 className="text-2xl font-extrabold text-ink-900 mb-3">
        {until ? t('auth.suspended.titleTemporary') : t('auth.suspended.titlePermanent')}
      </h1>

      <SuspensionReasonCard reason={reason} since={status?.suspendedAt ?? null} until={until} />

      <p className="text-sm text-ink-500 leading-relaxed mb-6 max-w-sm">
        {t(isGym ? 'auth.suspended.staff.scannerOnlyGym' : 'auth.suspended.staff.scannerOnlyCoach')}
      </p>

      <div className="w-full max-w-sm mb-6 space-y-3">
        {!status && !failed && (
          <div className="flex justify-center py-2" role="status"><Spinner /></div>
        )}
        {failed && (
          <div className="bg-amber-50 border border-amber-100 rounded-2xl px-4 py-3 text-sm text-amber-800" role="alert">
            <p>{t('auth.suspended.staff.statusFailed')}</p>
            <Button variant="outline" className="mt-3 h-10 px-5" onClick={load}>{t('common.tryAgain')}</Button>
          </div>
        )}
        {status && (status.scannerEnabled ? (
          <Link
            to={isGym ? '/gym/scan' : '/coach/scan'}
            className={buttonClass({ fullWidth: true, className: 'h-12 inline-flex items-center justify-center gap-2' })}
          >
            <QrCode className="w-5 h-5" /> {t('auth.suspended.staff.scan')}
          </Link>
        ) : (
          <p className="bg-ink-50 border border-ink-100 rounded-2xl px-4 py-3 text-sm text-ink-700">
            {t(isGym ? 'auth.suspended.staff.scannerOffGym' : 'auth.suspended.staff.scannerOffCoach')}
          </p>
        ))}
        {/* Owner decision 2026-09-20: a suspended gym still assigns package
            sessions waiting for a coach. Renders nothing when there are none. */}
        {status && isGym && <SuspendedGymPackageSessions />}
        <Button variant="outline" fullWidth className="h-12" onClick={logout}>
          {t('common.signOut')}
        </Button>
      </div>

      {/* Owner decision 2026-09-20: appeal the suspension to admin, in place of
          the old support-email pointer. */}
      <SuspensionAppeal suspendedAt={status?.suspendedAt ?? null} />
    </div>
  )
}
