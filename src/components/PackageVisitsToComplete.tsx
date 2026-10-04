import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { Button } from './Button'
import { ConfirmModal } from './ConfirmModal'
import { useFormat } from '../lib/format'
import { packagesApi } from '../api/packages'
import { ApiError } from '../api/client'
import type { PackageVisit } from '../types'

/**
 * Walk-ins on this coach's session-count package passes, waiting to be
 * completed (phase_bs). The scan only checked the client in; completing the
 * visit is what uses one of the package's sessions. "Didn't happen" takes
 * nothing. Renders nothing while there is nothing to complete.
 */
export function PackageVisitsToComplete({ coachProfileId }: { coachProfileId: number }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [items, setItems] = useState<PackageVisit[]>([])
  const [confirming, setConfirming] = useState<{ visit: PackageVisit; action: 'complete' | 'cancel' } | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  function load() {
    packagesApi.pendingVisits(coachProfileId).then(setItems).catch(() => setItems([]))
  }
  useEffect(load, [coachProfileId])

  async function confirm() {
    if (!confirming) return
    setBusy(true); setError(null)
    try {
      if (confirming.action === 'complete') await packagesApi.completeVisit(coachProfileId, confirming.visit.id)
      else await packagesApi.cancelVisit(coachProfileId, confirming.visit.id)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packageVisits.failed'))
    } finally {
      setBusy(false); setConfirming(null)
    }
  }

  if (items.length === 0 && !error) return null
  return (
    <div className="mb-4">
      <p className="text-sm font-bold text-ink-900">{t('coach.packageVisits.title')} ({items.length})</p>
      <p className="text-xs text-ink-500 mt-0.5 mb-2">{t('coach.packageVisits.intro')}</p>
      {error && <p className="text-xs text-red-600 mb-2">{error}</p>}
      <div className="space-y-2">
        {items.map(v => (
          <Card key={v.id} className="!p-3">
            <div className="flex justify-between items-baseline gap-3">
              <p className="text-sm font-semibold text-ink-900">{v.clientName}</p>
              <span className="text-[11px] text-ink-500 whitespace-nowrap">
                {fmt.date(v.attendedAt, { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}
              </span>
            </div>
            <p className="text-xs text-ink-700">{v.packageName}</p>
            <div className="grid grid-cols-2 gap-2 mt-2">
              <Button className="h-9 !text-xs" disabled={busy}
                onClick={() => setConfirming({ visit: v, action: 'complete' })}>
                {t('coach.packageVisits.complete')}
              </Button>
              <Button variant="ghost" className="h-9 !text-xs" disabled={busy}
                onClick={() => setConfirming({ visit: v, action: 'cancel' })}>
                {t('coach.packageVisits.didNotHappen')}
              </Button>
            </div>
          </Card>
        ))}
      </div>
      <ConfirmModal
        open={confirming !== null}
        title={confirming?.action === 'complete' ? t('coach.packageVisits.completeTitle') : t('coach.packageVisits.cancelTitle')}
        message={confirming ? t(confirming.action === 'complete'
          ? 'coach.packageVisits.completeMessage' : 'coach.packageVisits.cancelMessage',
        { client: confirming.visit.clientName, package: confirming.visit.packageName }) : ''}
        confirmLabel={confirming?.action === 'complete' ? t('coach.packageVisits.complete') : t('coach.packageVisits.didNotHappen')}
        busy={busy}
        onCancel={() => setConfirming(null)}
        onConfirm={() => void confirm()}
      />
    </div>
  )
}
