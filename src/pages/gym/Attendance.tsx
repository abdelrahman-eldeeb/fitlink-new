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

/**
 * One plain-English figure: a count, a sentence saying what it counts, and the
 * percentage underneath as support rather than as the headline.
 *
 * This replaced four tiles reading "Class attendance rate / Retention rate /
 * Churn rate / Memberships expired". Two of those were the same fact — churn
 * is defined as 100 minus retention, so the screen always showed a number and
 * its own opposite — and none of them said what was being divided by what.
 * "0 of 2 members renewed" needs no definition; "100% churn rate" does.
 */
function StatLine({
  count, of, sentence, footnote,
}: {
  count: number
  of: number
  sentence: string
  footnote?: string
}) {
  return (
    <Card className="py-4">
      <p className="text-2xl font-bold text-ink-900">
        {count} <span className="text-ink-400 font-semibold">of</span> {of}
      </p>
      <p className="text-sm text-ink-700 mt-0.5">{sentence}</p>
      {footnote && <p className="text-xs text-ink-500 mt-1">{footnote}</p>}
    </Card>
  )
}

/** Shown instead of a figure when there is nothing to divide — a rate over an
 *  empty set reads as 0% or 100% and means neither. */
function NothingYet({ text }: { text: string }) {
  return (
    <Card className="py-4">
      <p className="text-sm text-ink-500">{text}</p>
    </Card>
  )
}

/** US-30b — class turnout, most popular classes, and membership renewals. */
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
      <TopHeader title="Attendance" subtitle="Who turned up, and who stayed" showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <div className="flex gap-2">
          {PERIODS.map(p => (
            <button key={p.value} onClick={() => setPeriod(p.value)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                period === p.value ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
              }`}>
              {p.label}
            </button>
          ))}
        </div>

        {loading || !data ? <SkeletonStats tiles={4} /> : (
          <>
            <div className="space-y-3">
              {data.classPlacesBooked === 0 ? (
                <NothingYet text="No classes have been held in this period yet, so there's no turnout to show." />
              ) : (
                <StatLine
                  count={data.classPlacesAttended}
                  of={data.classPlacesBooked}
                  sentence="people who booked a class actually turned up"
                  footnote={`${data.classAttendanceRatePercent}% turnout${
                    data.classPlacesBooked - data.classPlacesAttended > 0
                      ? ` · ${data.classPlacesBooked - data.classPlacesAttended} didn't show`
                      : ''}`}
                />
              )}

              {data.membershipsExpiredInPeriod === 0 ? (
                <NothingYet text="No memberships ended in this period, so there's nothing to renew yet." />
              ) : (
                <StatLine
                  count={data.membershipsRenewedInPeriod}
                  of={data.membershipsExpiredInPeriod}
                  sentence="members bought again after their membership ended"
                  footnote={`${data.membershipsExpiredInPeriod - data.membershipsRenewedInPeriod} didn't come back`}
                />
              )}
            </div>

            <div>
              <p className="font-bold text-ink-900 mb-2">Most Popular Classes</p>
              {data.mostPopularClasses.length === 0 ? (
                <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                  title="No class registrations yet"
                  description="Once clients start registering, your busiest classes show up here."
                  action={{ label: 'Schedule a class', to: '/gym/classes' }} />
              ) : (
                <div className="space-y-2">
                  {data.mostPopularClasses.map((c, i) => (
                    <Card key={c.className} className="flex justify-between items-center">
                      <p className="font-medium text-ink-900">
                        <span className="text-ink-400 mr-2">#{i + 1}</span>{c.className}
                      </p>
                      <span className="text-sm text-brand font-semibold">{c.registrationCount} signups</span>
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
