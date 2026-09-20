import { useCallback, useEffect, useState } from 'react'
import { Ban } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '../../components/Button'
import { SuspensionAppeal, SuspensionReasonCard } from '../../components/SuspensionAppeal'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import type { AccountStatusResponse } from '../../types'

/**
 * Everything a suspended client sees (owner decision 2026-09-20): why, since
 * and until when, and an appeal to admin with its status and reply. The
 * client's session reaches exactly the calls made here and sign-out
 * (SuspendedAccountAccess) — nothing in the app underneath is mounted.
 *
 * <p>A suspended admin lands here too, straight from sign-in, but its session
 * reaches nothing: no calls, just who to ask. Reinstated in the meantime, the
 * status says so and the app reloads into the normal home screen.
 */
export function AccountSuspended() {
  const { t } = useTranslation()
  const { user, logout } = useAuth()
  const [status, setStatus] = useState<AccountStatusResponse | null>(null)
  const isAdmin = user?.role === 'ADMIN'

  const load = useCallback(() => {
    if (!user || isAdmin) return
    authApi.accountStatus()
      .then(s => {
        // A full reload: the app's own state was never built for this account.
        if (!s.suspended) window.location.replace('/')
        else setStatus(s)
      })
      // The reason from sign-in stands in; the appeal section reports its own failure.
      .catch(() => {})
  }, [user, isAdmin])

  useEffect(() => { load() }, [load])

  const until = status?.suspendedUntil ?? user?.suspendedUntil ?? null
  const reason = status?.reason ?? user?.suspensionReason ?? null

  return (
    <div className="app-shell flex flex-col items-center justify-[safe_center] text-center px-8 overflow-y-auto py-10">
      <div className="w-20 h-20 rounded-full bg-red-50 flex items-center justify-center mb-6 flex-shrink-0">
        <Ban className="w-10 h-10 text-red-600" />
      </div>
      {/* Two whole sentences rather than one with a swapped adjective: the
          suspended/disabled distinction lands on a different word in Arabic. */}
      <h1 className="text-2xl font-extrabold text-ink-900 mb-3">
        {until ? t('auth.suspended.titleTemporary') : t('auth.suspended.titlePermanent')}
      </h1>

      <SuspensionReasonCard reason={reason} since={status?.suspendedAt ?? null} until={until} />

      {isAdmin ? (
        <p className="text-sm text-ink-500 leading-relaxed mb-6 max-w-sm">{t('auth.suspended.adminLocked')}</p>
      ) : (
        <>
          <p className="text-sm text-ink-500 leading-relaxed mb-6 max-w-sm">{t('auth.suspended.mistakeHint')}</p>
          {user && <SuspensionAppeal suspendedAt={status?.suspendedAt ?? null} />}
        </>
      )}

      <Button variant="outline" className="w-full max-w-sm h-12 flex-shrink-0" onClick={logout}>
        {t('common.signOut')}
      </Button>
    </div>
  )
}
