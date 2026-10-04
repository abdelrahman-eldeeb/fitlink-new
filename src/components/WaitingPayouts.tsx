import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { CollapsibleSection } from './CollapsibleSection'
import { useFormat } from '../lib/format'
import type { WaitingPayoutResponse } from '../types'

/**
 * Card and credit money FitLink is holding for this coach or gym.
 *
 * Since a scan stopped paying anyone (admin sends the money afterwards), the
 * earnings figures stay flat until admin presses Send — and nothing said why.
 * This says why: which payments are only waiting on admin, and which still need
 * the client's code scanned. Read-only; the send is admin's.
 */
export function WaitingPayouts({ load }: { load: () => Promise<WaitingPayoutResponse[]> }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [items, setItems] = useState<WaitingPayoutResponse[] | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    load().then(setItems).catch(() => setFailed(true))
  }, [])

  // A late cancellation's kept half needs no scan, so it waits only on admin.
  const waitsOnAdmin = (p: WaitingPayoutResponse) => p.status === 'READY' || p.status === 'LATE_CANCELLATION'
    || p.status === 'PROCESSING' || p.status === 'FAILED'
  // A suspended payee's money is neither waiting on admin nor on a scan: it
  // is held until the account is reinstated, so it gets a group of its own.
  // Admin's own hold (phase_bt) is the same kind of wait: not on a scan, not
  // yet on a Send. Its reason is admin's and is not shown here.
  const suspended = (p: WaitingPayoutResponse) => p.status === 'PAYEE_SUSPENDED' || p.status === 'ON_HOLD'
  const ready = (items ?? []).filter(waitsOnAdmin)
  const onHold = (items ?? []).filter(suspended)
  const notReady = (items ?? []).filter(p => !waitsOnAdmin(p) && !suspended(p))
  const sum = (rows: WaitingPayoutResponse[]) => rows.reduce((s, p) => s + p.amount, 0)
  const title = items?.length ? `${t('payouts.title')} (${fmt.egp(sum(items))})` : t('payouts.title')

  function group(label: string, rows: WaitingPayoutResponse[]) {
    if (rows.length === 0) return null
    return (
      <div>
        <div className="flex justify-between items-baseline mb-2">
          <p className="text-xs font-semibold text-ink-700">{label} ({rows.length})</p>
          <p className="text-xs font-semibold text-ink-700 tabular-nums">{fmt.egp(sum(rows))}</p>
        </div>
        <div className="space-y-2">
          {rows.map(p => (
            <Card key={`${p.source}-${p.id}`} className="!p-3">
              <div className="flex justify-between items-baseline gap-3">
                <p className="text-sm font-semibold text-ink-900">{p.clientName}</p>
                <span className="text-xs font-semibold text-brand whitespace-nowrap tabular-nums">{fmt.egp(p.amount)}</span>
              </div>
              {/* A session's label is built in English on the server; the
                  others are the package, class or tier name, shown as is. */}
              <p className="text-xs text-ink-700 mt-0.5">
                {p.purpose === 'SESSION'
                  ? t('scanner.purpose.SESSION')
                  : `${p.itemLabel} · ${t(`scanner.purpose.${p.purpose}`)}`}
              </p>
              <p className="text-[11px] text-ink-500">
                {p.scannedAt
                  ? t('payouts.scannedOn', { date: fmt.date(p.scannedAt, { month: 'short', day: 'numeric' }) })
                  : p.paidAt && t('payouts.paidOn', { date: fmt.date(p.paidAt, { month: 'short', day: 'numeric' }) })}
              </p>
              <p className={`text-[11px] mt-1 font-medium ${p.status === 'SCANNER_NOT_BOOKED_ENTITY' || p.status === 'PAYEE_SUSPENDED' ? 'text-red-600' : 'text-ink-700'}`}>
                {t(`payouts.status.${p.status}`)}
              </p>
            </Card>
          ))}
        </div>
      </div>
    )
  }

  return (
    <CollapsibleSection title={title}>
      {failed ? (
        <p className="text-sm text-red-600 pt-3">{t('payouts.loadFailed')}</p>
      ) : !items ? null : items.length === 0 ? (
        <p className="text-sm text-ink-500 pt-3">{t('payouts.empty')}</p>
      ) : (
        <div className="pt-3 space-y-4">
          <p className="text-xs text-ink-500">{t('payouts.intro')}</p>
          {group(t('payouts.readyGroup'), ready)}
          {group(t('payouts.notScannedGroup'), notReady)}
          {group(t('payouts.suspendedGroup'), onHold)}
        </div>
      )}
    </CollapsibleSection>
  )
}
