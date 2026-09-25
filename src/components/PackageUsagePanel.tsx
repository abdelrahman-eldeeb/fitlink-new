import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useFormat } from '../lib/format'
import { packagesApi } from '../api/packages'
import type { PackageUsage } from '../types'

/**
 * A package's use, on demand (brief §40): for a session-count package what
 * was bought, used, left and booked, and each session or walk-in with whether
 * it was attended and whether it used a session; for a time-based one the
 * validity, visits and loyalty points. A session is used only when a scanned
 * session is completed by the coach.
 */
export function PackageUsagePanel({ clientProfileId, clientPackageId }: {
  clientProfileId: number
  clientPackageId: number
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [open, setOpen] = useState(false)
  const [usage, setUsage] = useState<PackageUsage | null>(null)
  const [failed, setFailed] = useState(false)

  function toggle() {
    const next = !open
    setOpen(next)
    if (next && !usage) {
      setFailed(false)
      packagesApi.usage(clientProfileId, clientPackageId).then(setUsage).catch(() => setFailed(true))
    }
  }

  const when = (iso: string | null) => iso ? fmt.date(iso, { month: 'short', day: 'numeric', year: 'numeric' }) : '—'

  return (
    <div className="mt-2">
      <button type="button" onClick={toggle} className="text-xs font-semibold text-brand" aria-expanded={open}>
        {open ? t('client.packages.usage.hide') : t('client.packages.usage.show')}
      </button>
      {open && (
        failed ? <p className="text-xs text-red-600 mt-2">{t('client.packages.usage.failed')}</p>
          : !usage ? null : (
            <div className="mt-2 rounded-card bg-surface-tint-1 p-3 space-y-1 text-xs text-ink-700">
              <p>{t('client.packages.usage.validity', { start: when(usage.startsAt), end: when(usage.expiresAt) })}
                {usage.daysLeft != null && ` · ${t('client.packages.usage.daysLeft', { count: usage.daysLeft })}`}</p>
              {usage.packageType === 'SESSION_COUNT' ? (
                <>
                  <p>{t('client.packages.usage.sessions', {
                    bought: usage.sessionsPurchased ?? 0, used: usage.sessionsUsed ?? 0,
                    left: usage.sessionsLeft ?? 0, held: usage.sessionsReserved ?? 0,
                  })}</p>
                  <p className="text-ink-500">{t('client.packages.usage.rule')}</p>
                </>
              ) : (
                <p>{t('client.packages.usage.visits', { count: usage.sessionsAttended, points: usage.pointsFromVisits })}</p>
              )}
              {usage.history.length > 0 && (
                <ul className="pt-1 space-y-1">
                  {usage.history.map(h => (
                    <li key={`${h.kind}-${h.id}`} className="flex justify-between gap-2">
                      <span>
                        {h.kind === 'BOOKING' ? t('client.packages.usage.session') : t('client.packages.usage.walkIn')}
                        {' · '}{h.at ? fmt.date(h.at, { month: 'short', day: 'numeric' }) : '—'}
                      </span>
                      <span className="text-ink-500 text-end">
                        {t(`client.packages.usage.status.${h.status}`, { defaultValue: h.status })}
                        {h.sessionUsed && ` · ${t('client.packages.usage.usedOne')}`}
                        {h.pointsAwarded ? ` · +${h.pointsAwarded}` : ''}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )
      )}
    </div>
  )
}
