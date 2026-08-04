import { useEffect, useState } from 'react'
import { AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { classIssuesApi, ClassIssueReportResponse } from '../../api/classIssues'
import { ApiError } from '../../api/client'

/** Admin's queue of gym-raised, class-level issue flags — distinct from
 *  the per-booking/registration Disputes queue since these have no single
 *  payer or refund target, just "something went wrong with this whole
 *  class, please look into it." */
export function AdminClassIssues() {
  const [issues, setIssues] = useState<ClassIssueReportResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [resolvingId, setResolvingId] = useState<number | null>(null)

  function load() {
    classIssuesApi.listOpen()
      .then(setIssues)
      .catch(() => setError('Could not load class issues.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function handleResolve(resolutionNotes: string) {
    if (resolvingId === null) return
    const id = resolvingId
    setResolvingId(null)
    setBusyId(id); setError(null)
    try {
      await classIssuesApi.resolve(id, resolutionNotes)
      setIssues(prev => prev.filter(x => x.id !== id))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not resolve this issue.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Class Issues" subtitle="Gym-flagged classes awaiting review" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Class Issues" subtitle="Gym-flagged classes awaiting review" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {issues.length === 0 ? (
          <EmptyState icon={<AlertTriangle className="w-6 h-6 text-teal-600" />} title="No open issues" />
        ) : (
          <div className="space-y-3">
            {issues.map(i => (
              <Card key={i.id}>
                <p className="font-semibold text-ink-900">{i.className}</p>
                <p className="text-xs text-ink-500 mb-2">
                  {i.gymName} · {new Date(i.classDate).toLocaleDateString(undefined, {
                    weekday: 'short', month: 'short', day: 'numeric',
                  })}
                </p>
                <p className="text-sm text-ink-700">"{i.reason}"</p>
                <p className="text-xs text-ink-400 mt-1">
                  Flagged {new Date(i.createdAt).toLocaleDateString()}
                </p>
                <Button className="w-full h-11 text-sm mt-3" disabled={busyId === i.id}
                  onClick={() => setResolvingId(i.id)}>
                  Mark resolved
                </Button>
              </Card>
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={resolvingId !== null}
        title="Resolve class issue"
        label="Resolution notes"
        onCancel={() => setResolvingId(null)}
        onConfirm={handleResolve}
      />
    </div>
  )
}
