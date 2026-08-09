import { useEffect, useState } from 'react'
import { Card } from './Card'
import { CollapsibleSection } from './CollapsibleSection'
import { useToast } from './Toast'
import { ApiError } from '../api/client'
import { cashPaymentsApi, type PendingCashPayment } from '../api/cashPayments'

/**
 * Cash that has been promised but not yet confirmed as received.
 *
 * Rendered for a coach (their own sessions) and for a gym (its classes, plus
 * the sessions of coaches affiliated to it — cash arrives at the gym desk).
 * Rejecting releases the seat, so the copy says so before the tap.
 */
export function PendingCashPayments({
  title,
  load,
}: {
  title: string
  load: () => Promise<PendingCashPayment[]>
}) {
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
      showToast(confirmed ? 'Payment confirmed' : 'Payment rejected — place released')
      // Drop it locally rather than refetching: it is no longer pending either way.
      setItems(prev => prev.filter(x => !(x.type === p.type && x.id === p.id)))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : 'Could not update that payment.', 'error')
    } finally {
      setBusyKey(null)
    }
  }

  // An empty queue is the normal state — don't take up room saying so.
  if (items.length === 0) return null

  return (
    <CollapsibleSection title={`${title} (${items.length})`}>
      <p className="text-xs text-ink-500 mb-3 pt-3">
        Confirm once the client has handed over the cash. Rejecting cancels the
        booking and gives the place back.
      </p>
      <div className="space-y-2">
        {items.map(p => {
          const key = `${p.type}-${p.id}`
          return (
            <Card key={key} className="!p-3">
              <div className="flex justify-between items-baseline gap-3">
                <p className="text-sm font-semibold text-ink-900">{p.clientName}</p>
                <span className="text-xs font-semibold text-teal-700 whitespace-nowrap">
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
                  className="flex-1 h-9 rounded-pill bg-teal-600 text-white text-xs font-semibold
                             disabled:opacity-50">
                  Confirm
                </button>
                <button
                  disabled={busyKey === key}
                  onClick={() => decide(p, false)}
                  className="flex-1 h-9 rounded-pill border border-ink-300 text-ink-700 text-xs
                             font-semibold disabled:opacity-50">
                  Reject
                </button>
              </div>
            </Card>
          )
        })}
      </div>
    </CollapsibleSection>
  )
}
