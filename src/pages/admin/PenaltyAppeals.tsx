import { useEffect, useState } from 'react'
import { ShieldAlert } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { TextField } from '../../components/Fields'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { penaltyAppealsApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import type { PenaltyAppealResponse } from '../../types'

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

/** US-65 — admin's queue of pending cancellation-penalty appeals. Approving
 *  one credits the disputed amount back to whichever party (client/coach/
 *  gym) was originally debited — see PenaltyAppealServiceImpl on the backend. */
export function AdminPenaltyAppeals() {
  const [appeals, setAppeals] = useState<PenaltyAppealResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [rejectingId, setRejectingId] = useState<number | null>(null)
  const [approvingId, setApprovingId] = useState<number | null>(null)
  const [reversalAmount, setReversalAmount] = useState('')

  function load() {
    penaltyAppealsApi.listPending()
      .then(setAppeals)
      .catch(() => setError('Could not load penalty appeals.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  function openApprove(a: PenaltyAppealResponse) {
    setApprovingId(a.id)
    setReversalAmount(String((a.chargeAmount - a.chargeReversedAmount).toFixed(2)))
  }

  async function handleApprove() {
    if (approvingId === null) return
    const id = approvingId
    setApprovingId(null)
    setBusyId(id); setError(null)
    try {
      await penaltyAppealsApi.respond(id, {
        decision: 'APPROVED',
        adminNotes: null,
        reversalAmount: reversalAmount.trim() ? Number(reversalAmount) : null,
      })
      showToast('Appeal approved')
      setAppeals(prev => prev.filter(x => x.id !== id))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve this appeal.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleReject(adminNotes: string) {
    if (rejectingId === null) return
    const id = rejectingId
    setRejectingId(null)
    setBusyId(id); setError(null)
    try {
      await penaltyAppealsApi.respond(id, { decision: 'REJECTED', adminNotes, reversalAmount: null })
      showToast('Appeal rejected')
      setAppeals(prev => prev.filter(x => x.id !== id))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject this appeal.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Penalty Appeals" subtitle="Review cancellation penalty appeals" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Penalty Appeals" subtitle="Review cancellation penalty appeals" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {appeals.length === 0 ? (
          <EmptyState icon={<ShieldAlert className="w-6 h-6 text-brand" />} title="No pending appeals" />
        ) : (
          <div className="space-y-3">
            {appeals.map(a => (
              <Card key={a.id}>
                <p className="font-semibold text-ink-900">{a.submittedByName}</p>
                <p className="text-xs text-ink-500 mb-2">
                  {a.payerType} penalty
                  {a.className && ` · ${a.className}`}
                  {' · '}{formatEGP(a.chargeAmount - a.chargeReversedAmount)} owed
                </p>
                <p className="text-sm text-ink-700">"{a.reason}"</p>
                {a.evidence && (
                  <img src={a.evidence} alt="Evidence" loading="lazy" decoding="async" className="mt-2 rounded-xl max-h-40 object-cover" />
                )}
                <p className="text-xs text-ink-500 mt-1">
                  Submitted {new Date(a.submittedAt).toLocaleDateString()}
                </p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={busyId === a.id}
                    onClick={() => openApprove(a)}>
                    Approve
                  </Button>
                  <Button variant="outline" className="flex-1 h-11 text-sm" disabled={busyId === a.id}
                    onClick={() => setRejectingId(a.id)}>
                    Reject
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      {approvingId !== null && (
        <Dialog label="Approve appeal" onClose={() => setApprovingId(null)}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-3">Approve appeal</p>
            <TextField
              label="Amount to credit back (EGP)"
              type="number"
              min={0}
              step="0.01"
              value={reversalAmount}
              onChange={e => setReversalAmount(e.target.value)}
            />
            <p className="text-xs text-ink-500 mt-1.5">
              Defaults to the full amount still owed — lower it for a partial reduction.
            </p>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setApprovingId(null)}>
                Cancel
              </Button>
              <Button className="flex-1 h-11" disabled={!reversalAmount.trim()} onClick={handleApprove}>
                Confirm
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      <PromptModal
        open={rejectingId !== null}
        title="Reject appeal"
        label="Reason (shown to the user)"
        onCancel={() => setRejectingId(null)}
        onConfirm={handleReject}
      />
    </div>
  )
}
