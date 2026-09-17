import { useEffect, useState } from 'react'
import { Scale } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { TextField } from '../../components/Fields'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { DisputeResponse } from '../../types'

type ResolveTarget = { dispute: DisputeResponse; refundIssued: boolean } | null

/** Admin screens are English-only, so money is formatted here rather than
 *  through useFormat — same as Dashboard and PenaltyAppeals. */
function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

/** The percentages worth one tap. Anything else is typed. */
const PRESETS = [25, 50, 75, 100]

/** Exactly one target id is set — see ck_disputes_one_source. Resolving and
 *  refunding work the same for all four; only the label differs. */
function disputeKind(d: DisputeResponse) {
  if (d.bookingId != null)            return 'Session dispute'
  if (d.classRegistrationId != null)  return 'Class dispute'
  if (d.clientPackageId != null)      return 'Package dispute'
  if (d.clientMembershipId != null)   return 'Membership dispute'
  return 'Dispute'
}

/**
 * The refund half of resolving: how much of what the client paid to give back.
 *
 * Split out from the plain notes prompt because granting a refund is the one
 * decision here that moves money, and it needs the admin to see the figure they
 * are taking a percentage of. The EGP total is computed live and rounded the
 * same way the backend rounds it, so the number on the button is the number the
 * client receives — not an estimate that drifts by a piastre.
 */
function RefundModal({ dispute, busy, onCancel, onConfirm }: {
  dispute: DisputeResponse
  busy: boolean
  onCancel: () => void
  onConfirm: (notes: string, percentage: number) => void
}) {
  const [notes, setNotes] = useState('')
  const [percentage, setPercentage] = useState('100')

  const paid = dispute.amountPaid ?? 0
  const pct = Number(percentage)
  const validPct = Number.isFinite(pct) && pct > 0 && pct <= 100
  // Nothing was ever collected for this one — a prepaid booking, a free class,
  // or cash that never arrived. Refunding is still allowed (it resolves to
  // zero) but the admin should not be left wondering why the total is empty.
  const nothingPaid = paid <= 0
  const refund = validPct ? (paid * pct) / 100 : 0

  return (
    <Dialog label="Resolve with a refund" onClose={busy ? undefined : onCancel}
      className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
      <div className="bg-surface rounded-card w-full max-w-sm p-5">
        <p className="font-semibold text-ink-900">Resolve with a refund</p>
        <p className="text-xs text-ink-500 mt-0.5">{disputeKind(dispute)}</p>

        <div className="flex items-baseline justify-between mt-4 pb-3 border-b border-ink-100">
          <span className="text-xs text-ink-500">Client paid</span>
          <span className="text-sm font-semibold text-ink-900">{formatEGP(paid)}</span>
        </div>

        <div className="flex gap-2 mt-3">
          {PRESETS.map((p) => (
            <button
              key={p}
              type="button"
              onClick={() => setPercentage(String(p))}
              className={`flex-1 h-9 rounded-pill text-xs font-semibold transition-colors ${
                Number(percentage) === p
                  ? 'bg-brand-fill text-on-fill'
                  : 'border border-border-brand-subtle text-ink-700 hover:bg-surface-tint-1'
              }`}
            >
              {p}%
            </button>
          ))}
        </div>

        <div className="mt-3">
          <TextField
            label="Refund percentage"
            type="number"
            min={1}
            max={100}
            step={1}
            value={percentage}
            onChange={(e) => setPercentage(e.target.value)}
            error={percentage !== '' && !validPct ? 'Must be greater than 0 and at most 100.' : undefined}
            hint={nothingPaid ? 'No payment was ever completed for this — the refund will be EGP 0.00.' : undefined}
          />
        </div>

        <div className="flex items-baseline justify-between mt-3 p-3 rounded-card bg-surface-tint-1">
          <span className="text-xs text-ink-700">Client receives</span>
          <span className="text-base font-bold text-brand">{formatEGP(refund)}</span>
        </div>
        {/* Says where it lands, because "refund" reads as money back on a card
            and it is not — it is credit, and the same amount comes off the
            coach's and gym's balances the moment this is confirmed. */}
        <p className="text-[11px] text-ink-400 mt-1.5">
          Added to the client's My Credit, and taken back off the coach and gym.
        </p>

        <div className="mt-3">
          <TextField
            label="Resolution notes"
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
          />
        </div>

        <div className="flex gap-2 mt-4">
          <Button variant="ghost" className="flex-1 h-11" onClick={onCancel} disabled={busy}>
            Cancel
          </Button>
          <Button
            className="flex-1 h-11"
            loading={busy}
            disabled={busy || !validPct || !notes.trim()}
            onClick={() => onConfirm(notes.trim(), pct)}
          >
            {busy ? 'Resolving…' : `Refund ${formatEGP(refund)}`}
          </Button>
        </div>
      </div>
    </Dialog>
  )
}

export function AdminDisputes() {
  const [disputes, setDisputes] = useState<DisputeResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  // Replaces window.prompt() - same fragility as the coach/gym reject bug.
  const [resolving, setResolving] = useState<ResolveTarget>(null)

  function load() {
    disputesApi.listOpen().then(setDisputes)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load open disputes.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function handleResolve(resolutionNotes: string, refundPercentage?: number) {
    if (!resolving) return
    setBusyId(resolving.dispute.id)
    setError(null)
    try {
      await disputesApi.resolve(
        resolving.dispute.id, resolutionNotes, resolving.refundIssued, refundPercentage)
      load()
      setResolving(null)
    } catch (err) {
      // Left open on failure so the typed percentage and notes survive a
      // rejected submit — resolving is one-shot server-side, and retyping a
      // ruling from scratch is how the wrong number gets sent the second time.
      setError(err instanceof ApiError ? err.message : 'Could not resolve.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Disputes" subtitle="Open cases needing review" showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Disputes" subtitle="Open cases needing review" showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {disputes.length === 0 ? (
          <EmptyState icon={<Scale className="w-6 h-6 text-brand" />} title="No open disputes" />
        ) : (
          <div className="space-y-3 mt-3">
            {disputes.map((d) => (
              <Card key={d.id}>
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="text-xs font-semibold text-ink-700">
                      {/* A session or package dispute is against a coach, so it
                          names the coach; a class or membership one is against a
                          gym. Keyed off coachName rather than the id so a new kind
                          can't silently fall into the gym branch. */}
                      {d.coachName != null
                        ? `${d.coachName} ↔ ${d.clientName ?? 'Unknown client'}`
                        : `${d.clientName ?? 'Unknown client'} · ${d.gymName ?? 'Unknown gym'}`}
                    </p>
                    <p className="text-xs text-ink-500">{disputeKind(d)}</p>
                  </div>
                  {/* What is actually at stake, so the queue can be triaged
                      without opening each case. */}
                  {d.amountPaid != null && (
                    <span className="shrink-0 text-xs font-semibold text-ink-900">
                      {formatEGP(d.amountPaid)}
                    </span>
                  )}
                </div>
                <p className="text-sm text-ink-900 mt-1">{d.reason}</p>
                <div className="flex gap-2 mt-3">
                  <Button
                    className="flex-1 h-10"
                    disabled={busyId === d.id}
                    onClick={() => setResolving({ dispute: d, refundIssued: true })}
                  >
                    Resolve + Refund
                  </Button>
                  <Button
                    variant="outline"
                    className="flex-1 h-10"
                    disabled={busyId === d.id}
                    onClick={() => setResolving({ dispute: d, refundIssued: false })}
                  >
                    Resolve, No Refund
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      {/* Two different decisions, so two different dialogs: refusing a refund
          moves no money and only ever needed the notes. */}
      {resolving?.refundIssued && (
        <RefundModal
          dispute={resolving.dispute}
          busy={busyId === resolving.dispute.id}
          onCancel={() => setResolving(null)}
          onConfirm={handleResolve}
        />
      )}
      <PromptModal
        open={resolving !== null && !resolving.refundIssued}
        title="Resolution notes"
        label="Notes"
        onCancel={() => setResolving(null)}
        onConfirm={(notes) => handleResolve(notes)}
      />
    </div>
  )
}
