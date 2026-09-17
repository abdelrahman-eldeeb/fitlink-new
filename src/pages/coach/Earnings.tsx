import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Gift } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { WaitingPayouts } from '../../components/WaitingPayouts'
import { payoutsApi } from '../../api/qr'
import { Card } from '../../components/Card'
import { ExportPdfButton } from '../../components/ExportPdfButton'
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

const PERIODS: { value: ReportPeriod; labelKey: string }[] = [
  { value: 'WEEK', labelKey: 'period.WEEK' },
  { value: 'MONTH', labelKey: 'period.MONTH' },
  { value: 'YEAR', labelKey: 'period.YEAR' },
  { value: 'ALL', labelKey: 'period.ALL' },
]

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
  const { t } = useTranslation()
  const fmt = useFormat()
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
    t('coach.earnings.loadFailed'),
  )
  const statsSection = useSection(
    () => (profileId ? coachesApi.getOperationalStats(profileId, period) : null),
    [profileId, period],
    null as CoachOperationalStatsResponse | null,
    t('coach.earnings.statsFailed'),
  )
  const earnings = earningsSection.data
  const stats = statsSection.data

  useEffect(() => {
    if (!profileId) return
    loyaltyApi.analyticsForCoach(profileId).then(setPerkAnalytics).catch(() => {})
  }, [profileId])

  return (
    <div>
      <TopHeader title={t('nav.earnings')} subtitle={t('coach.earnings.subtitle')} showBack={false} />
      <div className="px-5 space-y-4 pb-8">

        {/* Cash a client said they would hand over but hasn't been confirmed
            yet — it isn't earnings until the coach says it arrived. */}
        {profileId && (
          <>
            <WaitingPayouts load={() => payoutsApi.waitingForCoach(profileId)} />
            <PendingCashPayments
              title={t('coach.earnings.pendingCash')}
              load={() => cashPaymentsApi.pendingSessionsForCoach(profileId)}
            />
          </>
        )}

        <div className="flex gap-2">
          {PERIODS.map(p => (
            <button key={p.value} onClick={() => setPeriod(p.value)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                period === p.value ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
              }`}>
              {t(p.labelKey)}
            </button>
          ))}
        </div>

        <SectionBody section={earningsSection} skeleton={<SkeletonStats tiles={2} />}>
          {earnings && (
          <>
            <Card className="!bg-brand-fill text-on-fill">
              <p className="text-xs font-semibold uppercase opacity-90">{t('coach.earnings.total')}</p>
              <p className="text-3xl font-bold mt-1">{fmt.egp(earnings.totalEarnings)}</p>
            </Card>

            <div className="grid grid-cols-2 gap-3">
              <StatCard label={t("coach.earnings.sessionsN", { count: earnings.sessionCount })} value={fmt.egp(earnings.sessionEarnings)} />
              <StatCard label={t("coach.earnings.packagesN", { count: earnings.packageCount })} value={fmt.egp(earnings.packageEarnings)} />
              {/* Only an affiliated coach is ever staffed onto a class, so an
                  independent one isn't shown a tile that reads zero forever. */}
              {earnings.classCount > 0 && (
                <StatCard label={t("coach.earnings.classesN", { count: earnings.classCount })} value={fmt.egp(earnings.classEarnings)} />
              )}
            </div>

            <Card>
              <p className="font-semibold text-ink-900 mb-2">{t('coach.earnings.trend')}</p>
              <LineChart points={earnings.trend.map(p => ({ label: fmt.trendLabel(p.label), value: p.amount }))}
                format={v => t('common.currency.egp', { amount: v })} />
            </Card>

            <ExportPdfButton load={() => coachesApi.exportEarnings(profileId!, period)}
              filename={`earnings-${period.toLowerCase()}.pdf`} />

          </>
          )}
        </SectionBody>

        <p className="font-bold text-ink-900 pt-2">{t('coach.earnings.operationalStats')}</p>
        <SectionBody section={statsSection} skeleton={<SkeletonStats tiles={4} />}>
          {stats && (
            <div className="grid grid-cols-2 gap-3">
              <StatCard label={t('coach.earnings.totalBookings')} value={stats.totalBookings} />
              <StatCard label={t('bookings.tab.completed')} value={stats.completedCount} />
              <StatCard label={t('coach.earnings.cancellationRate')} value={`${stats.cancellationRatePercent}%`} />
              <StatCard label={t('status.CANCELLED')} value={stats.cancelledCount} />
              <StatCard label={t('coach.earnings.clientRoster')} value={stats.clientRosterSize} />
              <StatCard label={t('coach.earnings.activeClients')} value={stats.activeClientCount} />
            </div>
          )}
        </SectionBody>

        <>
            {perkAnalytics.length > 0 && (
              <div>
                <p className="font-bold text-ink-900 pt-2 mb-2 inline-flex items-center gap-1.5">
                  <Gift className="w-4 h-4 text-brand" /> {t('reports.loyaltyPerks')}
                </p>
                <div className="space-y-2">
                  {perkAnalytics.map(p => (
                    <Card key={p.perkId}>
                      <div className="flex justify-between items-start">
                        <div>
                          <p className="font-semibold text-ink-900">{p.perkName}</p>
                          <p className="text-xs text-ink-500">{t('coach.earnings.points', { count: p.pointCost })}</p>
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
                              <span>{fmt.date(r.redeemedAt, { month: 'short', day: 'numeric' })}</span>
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
