import { useEffect, useState } from 'react'
import { Download, Gift } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { Card } from '../../components/Card'
import { LineChart } from '../../components/LineChart'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonStats } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { loyaltyApi } from '../../api/loyalty'
import { ApiError } from '../../api/client'
import type { CoachEarningsResponse, CoachOperationalStatsResponse, ReportPeriod, PerkAnalyticsResponse } from '../../types'

const PERIODS: { value: ReportPeriod; label: string }[] = [
  { value: 'WEEK', label: 'Week' },
  { value: 'MONTH', label: 'Month' },
  { value: 'YEAR', label: 'Year' },
  { value: 'ALL', label: 'All-time' },
]

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

function StatCard({ label, value }: { label: string; value: string | number }) {
  return (
    <Card className="text-center py-4">
      <p className="text-2xl font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}

/** US-29a/US-29b/US-31 — a coach's earnings breakdown + operational stats,
 *  with a PDF export of the earnings report. */
export function CoachEarnings() {
  const { profileId } = useAuth()
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
  const [perkAnalytics, setPerkAnalytics] = useState<PerkAnalyticsResponse[]>([])

  /* Money and operational stats are separate reports over the same period.
     Behind one Promise.all, a failure in either wiped both — and the earnings
     card, which is what the page is for, waited on the stats query. */
  const earningsSection = useSection(
    () => (profileId ? coachesApi.getEarnings(profileId, period) : null),
    [profileId, period],
    null as CoachEarningsResponse | null,
    'Could not load your earnings.',
  )
  const statsSection = useSection(
    () => (profileId ? coachesApi.getOperationalStats(profileId, period) : null),
    [profileId, period],
    null as CoachOperationalStatsResponse | null,
    'Could not load your operational stats.',
  )
  const earnings = earningsSection.data
  const stats = statsSection.data

  useEffect(() => {
    if (!profileId) return
    loyaltyApi.analyticsForCoach(profileId).then(setPerkAnalytics).catch(() => {})
  }, [profileId])

  return (
    <div>
      <TopHeader title="Earnings" subtitle="Your revenue and operational stats" showBack={false} />
      <div className="px-5 space-y-4 pb-8">

        {/* Cash a client said they would hand over but hasn't been confirmed
            yet — it isn't earnings until the coach says it arrived. */}
        {profileId && (
          <PendingCashPayments
            title="Pending cash payments"
            load={() => cashPaymentsApi.pendingSessionsForCoach(profileId)}
          />
        )}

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

        <SectionBody section={earningsSection} skeleton={<SkeletonStats tiles={2} />}>
          {earnings && (
          <>
            <Card className="!bg-brand-fill text-on-fill">
              <p className="text-xs font-semibold uppercase opacity-80">Total earnings</p>
              <p className="text-3xl font-bold mt-1">{formatEGP(earnings.totalEarnings)}</p>
            </Card>

            <div className="grid grid-cols-2 gap-3">
              <StatCard label={`Sessions (${earnings.sessionCount})`} value={formatEGP(earnings.sessionEarnings)} />
              <StatCard label={`Packages (${earnings.packageCount})`} value={formatEGP(earnings.packageEarnings)} />
            </div>

            <Card>
              <p className="font-semibold text-ink-900 mb-2">Trend</p>
              <LineChart points={earnings.trend.map(t => ({ label: t.label, value: t.amount }))} unit=" EGP" />
            </Card>

            <a href={coachesApi.earningsExportUrl(profileId!, period)} target="_blank" rel="noreferrer"
              className="w-full h-11 rounded-pill bg-ink-900 text-surface text-sm font-semibold
                         flex items-center justify-center gap-2">
              <Download className="w-4 h-4" /> Export PDF
            </a>

          </>
          )}
        </SectionBody>

        <p className="font-bold text-ink-900 pt-2">Operational Stats</p>
        <SectionBody section={statsSection} skeleton={<SkeletonStats tiles={4} />}>
          {stats && (
            <div className="grid grid-cols-2 gap-3">
              <StatCard label="Total bookings" value={stats.totalBookings} />
              <StatCard label="Completed" value={stats.completedCount} />
              <StatCard label="Cancellation rate" value={`${stats.cancellationRatePercent}%`} />
              <StatCard label="Cancelled" value={stats.cancelledCount} />
              <StatCard label="Client roster" value={stats.clientRosterSize} />
              <StatCard label="Active clients" value={stats.activeClientCount} />
            </div>
          )}
        </SectionBody>

        <>
            {perkAnalytics.length > 0 && (
              <div>
                <p className="font-bold text-ink-900 pt-2 mb-2 inline-flex items-center gap-1.5">
                  <Gift className="w-4 h-4 text-brand" /> Loyalty Perks
                </p>
                <div className="space-y-2">
                  {perkAnalytics.map(p => (
                    <Card key={p.perkId}>
                      <div className="flex justify-between items-start">
                        <div>
                          <p className="font-semibold text-ink-900">{p.perkName}</p>
                          <p className="text-xs text-ink-500">{p.pointCost} points</p>
                        </div>
                        <p className="text-sm font-bold text-brand">
                          {p.redemptionCount}{p.redemptionLimit ? `/${p.redemptionLimit}` : ''}
                        </p>
                      </div>
                      {p.redeemers.length > 0 && (
                        <div className="mt-2 pt-2 border-t border-ink-100 space-y-1">
                          {p.redeemers.map((r, i) => (
                            <div key={i} className="flex justify-between text-xs text-ink-500">
                              <span>{r.clientFullName}</span>
                              <span>{new Date(r.redeemedAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })}</span>
                            </div>
                          ))}
                        </div>
                      )}
                    </Card>
                  ))}
                </div>
              </div>
            )}
        </>
      </div>
    </div>
  )
}
