import { useEffect, useState } from 'react'
import { AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import type { FlaggedCoachResponse } from '../../types'

/** US-58b — coaches auto-flagged after crossing the cancellation-strike threshold. */
export function AdminFlaggedCoaches() {
  const [coaches, setCoaches] = useState<FlaggedCoachResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    coachesApi.listFlagged().then(setCoaches)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load flagged coaches.'))
      .finally(() => setLoading(false))
  }, [reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Flagged Coaches" subtitle="Repeated session cancellations pending review" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Flagged Coaches" subtitle="Repeated session cancellations pending review" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {coaches.length === 0 ? (
          <EmptyState icon={<AlertTriangle className="w-6 h-6 text-teal-600" />} title="No flagged coaches" />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <Card key={c.coachProfileId} className="border border-red-100 bg-red-50 flex justify-between items-center">
                <div>
                  <p className="font-semibold text-ink-900">{c.fullName}</p>
                  <p className="text-xs text-red-600">
                    {c.cancellationStrikes} cancellation strikes
                  </p>
                </div>
                <p className="text-sm font-bold text-red-700">EGP {c.creditBalance.toFixed(2)}</p>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
