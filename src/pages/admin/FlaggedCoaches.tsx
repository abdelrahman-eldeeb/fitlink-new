import { useEffect, useState } from 'react'
import { AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { coachesApi } from '../../api/coaches'
import type { FlaggedCoachResponse } from '../../types'

/** US-58b — coaches auto-flagged after crossing the cancellation-strike threshold. */
export function AdminFlaggedCoaches() {
  const [coaches, setCoaches] = useState<FlaggedCoachResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    coachesApi.listFlagged().then(setCoaches).finally(() => setLoading(false))
  }, [])

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Flagged Coaches" subtitle="Repeated session cancellations pending review" />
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
