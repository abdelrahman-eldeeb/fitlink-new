import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { CollapsibleSection } from './CollapsibleSection'
import { useToast } from './Toast'
import { ApiError } from '../api/client'
import { cashPaymentsApi, type PendingCashPayment } from '../api/cashPayments'

/** Mirrors CashPaymentService.UNPAID_WINDOW_HOURS. */
const UNPAID_WINDOW_HOURS = 1

/**
 * Marking something unpaid only works between the end of the session and an
 * hour later. Offering the button outside that window just produces a 409, so
 * it is disabled with the reason shown instead.
 */
function unpaidWindow(p: PendingCashPayment) {
  const end = new Date(`${p.date}T${p.endTime}`)
  const closes = new Date(end.getTime() + UNPAID_WINDOW_HOURS * 3600_000)
  const now = new Date()
  if (now < end) return { open: false, reasonKey: 'cash.notYetEnded' }
  if (now > closes) return { open: false, reasonKey: 'cash.windowClosed' }
  return { open: true, reasonKey: '' }
}

/**
 * Cash that has been promised but not yet confirmed as received.
 *
 * Rendered for a coach (their own sessions and bookings) and for a gym (its
 * classes, plus the sessions of coaches affiliated to it — cash arrives at the
 * gym desk). Marking unpaid releases the place and charges the client, so the
 * copy says so before the tap.
 */
export function PendingCashPayments({
  title,
  load,
}: {
  title: string
  load: () => Promise<PendingCashPayment[]>
}) {
  const { t } = useTranslation()
  const [items, setItems] = useState<PendingCashPayment[]>([])
  const [busyKey, setBusyKey] = useState<string | null>(null)
  const { showToast } = useToast()

  function refresh() {
    load().then(setItems).catch(() => setItems([]))
  }
  useEffect(refresh, [])

  async function decide(p: PendingCashPayment, confirmed: boolean) {
    setBusyKey(`${p.type}-${p.id}`)
    try {
      await (confirmed ? cashPaymentsApi.confirm(p) : cashPaymentsApi.reject(p))
      showToast(confirmed ? t('cash.accepted') : t('cash.markedUnpaid'))
      // Drop it locally rather than refetching: it is no longer pending either way.
      setItems(prev => prev.filter(x => !(x.type === p.type && x.id === p.id)))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('cash.updateFailed'), 'error')
    } finally {
      setBusyKey(null)
    }
  }

  /* The section always renders, empty or not — the package and membership cash
     queues do the same. Hiding it when empty made the feature look missing
     rather than clear, with no way to tell the two apart. */
  return (
    <CollapsibleSection title={`${title}${items.length ? ` (${items.length})` : ''}`}>
      {items.length === 0 ? (
        <p className="text-sm text-ink-500 pt-3">
          Nothing waiting. A session or class paid in cash lands here, and stays
          until you accept the money or mark it unpaid.
        </p>
      ) : (
      <>
      <p className="text-xs text-ink-500 mb-3 pt-3">
        Accept once the client has handed over the cash. Unpaid cancels the
        booking, releases the place and charges them the amount owed — it can
        only be used in the hour after the session ends.
      </p>
      <div className="space-y-2">
        {items.map(p => {
          const key = `${p.type}-${p.id}`
          const unpaid = unpaidWindow(p)
          return (
            <Card key={key} className="!p-3">
              <div className="flex justify-between items-baseline gap-3">
                <p className="text-sm font-semibold text-ink-900">{p.clientName}</p>
                <span className="text-xs font-semibold text-brand whitespace-nowrap">
                  EGP {p.amountEgp}
                </span>
              </div>
              <p className="text-xs text-ink-600 mt-0.5">{p.title}</p>
              <p className="text-[11px] text-ink-400">
                {p.date} · {p.startTime.slice(0, 5)}
              </p>
              <div className="flex gap-2 mt-2.5">
                <button
                  disabled={busyKey === key}
                  onClick={() => decide(p, true)}
                  className="flex-1 h-9 rounded-pill bg-brand-fill text-on-fill text-xs font-semibold
                             disabled:opacity-50">
                  {t('client.inquiries.accept')}
                </button>
                <button
                  disabled={busyKey === key || !unpaid.open}
                  onClick={() => decide(p, false)}
                  className="flex-1 h-9 rounded-pill border border-ink-300 text-ink-700 text-xs
                             font-semibold disabled:opacity-40">
                  {t('penalty.unpaid')}
                </button>
              </div>
              {!unpaid.open && (
                <p className="text-[11px] text-ink-400 mt-1.5">{unpaid.reasonKey && t(unpaid.reasonKey)}</p>
              )}
            </Card>
          )
        })}
      </div>
      </>
      )}
    </CollapsibleSection>
  )
}
