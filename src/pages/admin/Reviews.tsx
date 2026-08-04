import { useEffect, useState } from 'react'
import { Flag } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
import { SkeletonList } from '../../components/Skeleton'
import { reviewModerationApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { ModeratedReviewResponse } from '../../types'

const TYPE_LABEL: Record<string, string> = {
  COACH: 'Coach session',
  GYM: 'Gym class',
  PACKAGE: 'Coach package',
}

/** US-34 — flagged reviews are hidden from public listings the instant
 *  they're submitted; this is where an admin decides whether to publish
 *  or permanently reject them. */
export function AdminReviews() {
  const [reviews, setReviews] = useState<ModeratedReviewResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    reviewModerationApi.listPending()
      .then(setReviews)
      .catch(() => setError('Could not load flagged reviews.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function handleDecision(r: ModeratedReviewResponse, decision: 'approve' | 'reject') {
    setBusyId(r.id); setError(null)
    try {
      if (decision === 'approve') await reviewModerationApi.approve(r.reviewType, r.id)
      else await reviewModerationApi.reject(r.reviewType, r.id)
      setReviews(prev => prev.filter(x => !(x.id === r.id && x.reviewType === r.reviewType)))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update this review.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Flagged Reviews" subtitle="Hidden from clients until you decide" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Flagged Reviews" subtitle="Hidden from clients until you decide" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {reviews.length === 0 ? (
          <EmptyState icon={<Flag className="w-6 h-6 text-teal-600" />} title="No flagged reviews"
            description="Reviews only land here when they trip the automatic content filter." />
        ) : (
          <div className="space-y-3">
            {reviews.map(r => (
              <Card key={`${r.reviewType}-${r.id}`}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{r.clientFullName}</p>
                    <p className="text-xs text-ink-500">
                      {TYPE_LABEL[r.reviewType] ?? r.reviewType} · {r.targetName}
                    </p>
                  </div>
                  <Badge tone="amber">Pending</Badge>
                </div>
                <StarRating value={r.stars} size={14} />
                {r.reviewText && <p className="text-sm text-ink-700 mt-2">"{r.reviewText}"</p>}
                <p className="text-xs text-ink-400 mt-1">{new Date(r.createdAt).toLocaleDateString()}</p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={busyId === r.id}
                    onClick={() => handleDecision(r, 'approve')}>
                    Approve
                  </Button>
                  <Button variant="outline" className="flex-1 h-11 text-sm" disabled={busyId === r.id}
                    onClick={() => handleDecision(r, 'reject')}>
                    Reject
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
