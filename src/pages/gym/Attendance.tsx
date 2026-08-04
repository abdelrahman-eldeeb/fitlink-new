import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonStats } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { Users } from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { GymAttendanceChurnResponse, ReportPeriod } from '../../types'

const PERIODS: { value: ReportPeriod; label: string }[] = [
  { value: 'WEEK', label: 'Week' },
  { value: 'MONTH', label: 'Month' },
  { value: 'YEAR', label: 'Year' },
  { value: 'ALL', label: 'All-time' },
]

function StatCard({ label, value }: { label: string; value: string | number }) {
  return (
    <Card className="text-center py-4">
      <p className="text-2xl font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}

/** US-30b — class attendance rate, most popular classes, and membership
 *  churn/retention for a gym. */
export function GymAttendance() {
  const { profileId } = useAuth()
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
  const [data, setData] = useState<GymAttendanceChurnResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    setLoadError(null)
    gymsApi.getAttendanceChurn(profileId, period).then(setData)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load attendance.'))
      .finally(() => setLoading(false))
  }, [profileId, period, reloadKey])

  return (
    <div>
      <TopHeader title="Attendance & Churn" subtitle="Class turnout and membership retention" showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <div className="flex gap-2">
          {PERIODS.map(p => (
            <button key={p.value} onClick={() => setPeriod(p.value)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                period === p.value ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-600'
              }`}>
              {p.label}
            </button>
          ))}
        </div>

        {loading || !data ? <SkeletonStats tiles={4} /> : (
          <>
            <div className="grid grid-cols-2 gap-3">
              <StatCard label="Class attendance rate" value={`${data.classAttendanceRatePercent}%`} />
              <StatCard label="Retention rate" value={`${data.retentionRatePercent}%`} />
              <StatCard label="Churn rate" value={`${data.churnRatePercent}%`} />
              <StatCard label="Memberships expired" value={data.membershipsExpiredInPeriod} />
            </div>

            <div>
              <p className="font-bold text-ink-900 mb-2">Most Popular Classes</p>
              {data.mostPopularClasses.length === 0 ? (
                <EmptyState icon={<Users className="w-6 h-6 text-teal-600" />} title="No class registrations yet" />
              ) : (
                <div className="space-y-2">
                  {data.mostPopularClasses.map((c, i) => (
                    <Card key={c.className} className="flex justify-between items-center">
                      <p className="font-medium text-ink-900">
                        <span className="text-ink-400 mr-2">#{i + 1}</span>{c.className}
                      </p>
                      <span className="text-sm text-teal-700 font-semibold">{c.registrationCount} signups</span>
                    </Card>
                  ))}
                </div>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  )
}
