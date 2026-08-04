import { useEffect, useState } from 'react'
import { Gavel } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { appealsApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { AppealResponse } from '../../types'

/** US-36 — admin's queue of pending suspension appeals. Approving one
 *  reactivates the account (see AppealServiceImpl.respond on the backend). */
export function AdminAppeals() {
  const [appeals, setAppeals] = useState<AppealResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [rejectingId, setRejectingId] = useState<number | null>(null)

  function load() {
    appealsApi.listPending()
      .then(setAppeals)
      .catch(() => setError('Could not load appeals.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function handleApprove(a: AppealResponse) {
    setBusyId(a.id); setError(null)
    try {
      await appealsApi.respond(a.id, { decision: 'APPROVED', adminNotes: null })
      showToast('Appeal approved')
      setAppeals(prev => prev.filter(x => x.id !== a.id))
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
      await appealsApi.respond(id, { decision: 'REJECTED', adminNotes })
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
      <TopHeader title="Suspension Appeals" subtitle="Review appeals from suspended accounts" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Suspension Appeals" subtitle="Review appeals from suspended accounts" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {appeals.length === 0 ? (
          <EmptyState icon={<Gavel className="w-6 h-6 text-teal-600" />} title="No pending appeals" />
        ) : (
          <div className="space-y-3">
            {appeals.map(a => (
              <Card key={a.id}>
                <p className="font-semibold text-ink-900">{a.userFullName}</p>
                <p className="text-xs text-ink-500 mb-2">{a.userEmail}</p>
                <p className="text-sm text-ink-700">"{a.reason}"</p>
                <p className="text-xs text-ink-400 mt-1">
                  Submitted {new Date(a.submittedAt).toLocaleDateString()}
                </p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={busyId === a.id}
                    onClick={() => handleApprove(a)}>
                    Approve &amp; Reactivate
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
