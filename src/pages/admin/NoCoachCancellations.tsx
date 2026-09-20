import { useEffect, useState } from 'react'
import { CalendarX } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { ConfirmModal } from '../../components/ConfirmModal'
import { SkeletonList } from '../../components/Skeleton'
import {
  noCoachCancellationsApi, NoCoachCancelledClass, NoCoachParticipant,
} from '../../api/noCoachCancellations'
import { ApiError } from '../../api/client'

function formatEGP(n: number) {
  return `EGP ${Number(n).toFixed(2)}`
}

/** What a place's status means, in the admin's words. */
const STATUS_NOTE: Record<NoCoachParticipant['status'], string> = {
  HELD: 'Held in admin credit',
  REFUNDED: 'Refunded',
  PAID_OUT: 'Already paid out before the cancellation — a refund takes it back off the coach and the gym',
}

/** A refund the admin is about to confirm: one place, or every held place of a class. */
type Pending =
  | { kind: 'one'; cls: NoCoachCancelledClass; place: NoCoachParticipant }
  | { kind: 'all'; cls: NoCoachCancelledClass }

/**
 * Classes the system cancelled because they still had no coach 2 hours before
 * the start (owner decision 2026-09-20). Their payments were not refunded
 * automatically: they stay held in admin credit, unsendable, until admin
 * refunds them here — one place, or all of a class at once. The server
 * re-checks every press, so a second press or a second admin refunds nothing.
 */
export function AdminNoCoachCancellations() {
  const [classes, setClasses] = useState<NoCoachCancelledClass[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [pending, setPending] = useState<Pending | null>(null)
  const [busy, setBusy] = useState(false)

  function load() {
    return noCoachCancellationsApi.list()
      .then(setClasses)
      .catch(() => setError('Could not load classes cancelled for no coach.'))
      .finally(() => setLoading(false))
  }
  useEffect(() => { load() }, [])

  async function confirm() {
    if (!pending) return
    setBusy(true); setError(null); setNotice(null)
    try {
      if (pending.kind === 'one') {
        await noCoachCancellationsApi.refundOne(pending.place.registrationId)
        setNotice(`Refunded ${formatEGP(pending.place.refundable)} to ${pending.place.clientName} for “${pending.cls.className}”.`)
      } else {
        const r = await noCoachCancellationsApi.refundAll(pending.cls.classScheduleId)
        setNotice(r.refunded === 0
          ? `Nothing left to refund for “${pending.cls.className}”.`
          : `Refunded ${r.refunded} place${r.refunded === 1 ? '' : 's'} (${formatEGP(r.total)}) for “${pending.cls.className}”.`)
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not refund.')
    } finally {
      setBusy(false)
      setPending(null)
      // Whatever happened, show the server's state rather than a guess.
      load()
    }
  }

  const header = (
    <TopHeader title="Classes cancelled for no coach"
      subtitle="Held payments waiting for your refund decision" />
  )

  if (loading) return (
    <div>
      {header}
      <div className="px-5 pt-1"><SkeletonList rows={3} /></div>
    </div>
  )

  return (
    <div>
      {header}
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {notice && (
          <p role="status" className="text-sm text-ink-700 bg-surface rounded-xl px-3 py-2 mb-3 shadow-card">{notice}</p>
        )}
        <p className="text-xs text-ink-500 mb-3">
          A class whose coach was suspended is cancelled automatically if the gym has not assigned a new coach
          2 hours before it starts. Its clients’ payments stay held here — they cannot be sent to the gym — until
          you refund them to the clients’ My Credit.
        </p>
        {classes.length === 0 ? (
          <EmptyState icon={<CalendarX className="w-6 h-6 text-brand" />} title="No classes cancelled for no coach" />
        ) : (
          <div className="space-y-3">
            {classes.map(c => (
              <Card key={c.classScheduleId}>
                <div className="flex justify-between items-start gap-2">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900 truncate">{c.className}</p>
                    <p className="text-xs text-ink-500">
                      {c.gymName} · {new Date(c.classDate).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })} · {String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                    </p>
                    <p className="text-xs text-ink-400">
                      Cancelled {new Date(c.cancelledAt).toLocaleString()}
                    </p>
                  </div>
                  {c.refundableCount > 0 && (
                    <p className="shrink-0 text-sm font-bold text-ink-900">{formatEGP(c.refundableTotal)}</p>
                  )}
                </div>

                {c.participants.length === 0 ? (
                  <p className="text-xs text-ink-500 mt-2">Nobody had paid for a place.</p>
                ) : (
                  <div className="mt-2 divide-y divide-ink-100">
                    {c.participants.map(p => (
                      <div key={p.registrationId} className="py-2 flex items-center justify-between gap-2">
                        <div className="min-w-0">
                          <p className="text-sm font-medium text-ink-900 truncate">{p.clientName}</p>
                          <p className="text-xs text-ink-500">
                            Paid {formatEGP(p.amountPaid)} by {p.paymentMethod === 'VISA' ? 'card or credit' : p.paymentMethod.toLowerCase()}
                            {' · '}{STATUS_NOTE[p.status]}
                            {p.status === 'HELD' && p.refundable < p.amountPaid && ` (${formatEGP(p.refundable)} still held)`}
                          </p>
                        </div>
                        {(p.status === 'HELD' || p.status === 'PAID_OUT') && (
                          <Button variant="outline" className="shrink-0 h-9 text-xs px-3" disabled={busy}
                            onClick={() => setPending({ kind: 'one', cls: c, place: p })}>
                            Refund {formatEGP(p.refundable)}
                          </Button>
                        )}
                      </div>
                    ))}
                  </div>
                )}

                {c.refundableCount > 1 && (
                  <Button className="w-full h-11 text-sm mt-3" disabled={busy}
                    onClick={() => setPending({ kind: 'all', cls: c })}>
                    Refund all {c.refundableCount} ({formatEGP(c.refundableTotal)})
                  </Button>
                )}
              </Card>
            ))}
          </div>
        )}
      </div>

      <ConfirmModal
        open={pending !== null}
        busy={busy}
        title={pending?.kind === 'all' ? 'Refund every place still owed?' : 'Refund this place?'}
        message={pending === null ? '' : pending.kind === 'one'
          ? `${formatEGP(pending.place.refundable)} goes to ${pending.place.clientName}’s My Credit for “${pending.cls.className}”, ${pending.place.status === 'PAID_OUT' ? 'taken back off the coach and the gym who were paid' : 'out of admin credit'}. This can’t be undone.`
          : `${formatEGP(pending.cls.refundableTotal)} goes to the My Credit of ${pending.cls.refundableCount} clients of “${pending.cls.className}”. Money already paid out is taken back off the coach and the gym who were paid. This can’t be undone.`}
        confirmLabel="Refund"
        onCancel={() => setPending(null)}
        onConfirm={confirm}
      />
    </div>
  )
}
