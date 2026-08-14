import { useEffect, useState } from 'react'
import { Scale } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { DisputeResponse } from '../../types'

type ResolveTarget = { disputeId: number; refundIssued: boolean } | null

/** Exactly one target id is set — see ck_disputes_one_source. Resolving and
 *  refunding work the same for all four; only the label differs. */
function disputeKind(d: DisputeResponse) {
  if (d.bookingId != null)            return 'Session dispute'
  if (d.classRegistrationId != null)  return 'Class dispute'
  if (d.clientPackageId != null)      return 'Package dispute'
  if (d.clientMembershipId != null)   return 'Membership dispute'
  return 'Dispute'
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

  async function handleResolve(resolutionNotes: string) {
    if (!resolving) return
    setBusyId(resolving.disputeId)
    setError(null)
    try {
      await disputesApi.resolve(resolving.disputeId, resolutionNotes, resolving.refundIssued)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not resolve.')
    } finally {
      setBusyId(null)
      setResolving(null)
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
                <p className="text-sm text-ink-900 mt-1">{d.reason}</p>
                <div className="flex gap-2 mt-3">
                  <Button
                    className="flex-1 h-10"
                    disabled={busyId === d.id}
                    onClick={() => setResolving({ disputeId: d.id, refundIssued: true })}
                  >
                    Resolve + Refund
                  </Button>
                  <Button
                    variant="outline"
                    className="flex-1 h-10"
                    disabled={busyId === d.id}
                    onClick={() => setResolving({ disputeId: d.id, refundIssued: false })}
                  >
                    Resolve, No Refund
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={resolving !== null}
        title="Resolution notes"
        label="Notes"
        onCancel={() => setResolving(null)}
        onConfirm={handleResolve}
      />
    </div>
  )
}
