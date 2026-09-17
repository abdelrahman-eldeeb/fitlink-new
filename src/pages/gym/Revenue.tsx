import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Gift, AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { WaitingPayouts } from '../../components/WaitingPayouts'
import { payoutsApi } from '../../api/qr'
import { Card } from '../../components/Card'
import { ExportPdfButton } from '../../components/ExportPdfButton'
import { LineChart } from '../../components/LineChart'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { SkeletonStats } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { loyaltyApi } from '../../api/loyalty'
import { penaltyApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import type { GymRevenueResponse, PenaltyChargeResponse, ReportPeriod, PerkAnalyticsResponse } from '../../types'

const PERIODS: { value: ReportPeriod; labelKey: string }[] = [
  { value: 'DAY', labelKey: 'period.DAY' },
  { value: 'WEEK', labelKey: 'period.WEEK' },
  { value: 'MONTH', labelKey: 'period.MONTH' },
  { value: 'YEAR', labelKey: 'period.YEAR' },
  { value: 'ALL', labelKey: 'period.ALL' },
]

function StatCard({ label, value }: { label: string; value: string | number }) {
  return (
    <Card className="text-center py-4">
      <p className="text-xl font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}

/** US-30a/US-31 — a gym's revenue breakdown by membership/class/penalty
 *  income, plus its cut of affiliated coaches' session payments, with a
 *  PDF export. */
export function GymRevenue() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
  const [revenue, setRevenue] = useState<GymRevenueResponse | null>(null)
  const [perkAnalytics, setPerkAnalytics] = useState<PerkAnalyticsResponse[]>([])
  const [penaltyBalance, setPenaltyBalance] = useState<number | null>(null)
  const [penaltyCharges, setPenaltyCharges] = useState<PenaltyChargeResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    setLoadError(null)
    gymsApi.getRevenue(profileId, period).then(setRevenue)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('coach.home.revenueFailed')))
      .finally(() => setLoading(false))
  }, [profileId, period, reloadKey])

  useEffect(() => {
    if (!profileId) return
    loyaltyApi.analyticsForGym(profileId).then(setPerkAnalytics).catch(() => {})
    penaltyApi.getGymBalance(profileId).then(b => setPenaltyBalance(b.balance)).catch(() => {})
    penaltyApi.listChargesForGym(profileId).then(setPenaltyCharges).catch(() => {})
  }, [profileId])

  return (
    <div>
      <TopHeader title={t('nav.revenue')} subtitle={t('gym.revenue.subtitle')} showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        {/* Cash owed to this gym: its own classes, plus sessions run by the
            coaches affiliated to it — that money changes hands at the desk. */}
        {profileId && (
          <>
            <WaitingPayouts load={() => payoutsApi.waitingForGym(profileId)} />
            <PendingCashPayments
              title={t('gym.revenue.pendingClassPayments')}
              load={() => cashPaymentsApi.pendingClassesForGym(profileId)}
            />
            <PendingCashPayments
              title={t('gym.revenue.pendingSessionPayments')}
              load={() => cashPaymentsApi.pendingSessionsForGym(profileId)}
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

        {penaltyBalance != null && penaltyBalance < 0 && (
          <Card className="border border-red-100 bg-red-50">
            <p className="font-semibold text-red-700 inline-flex items-center gap-1.5">
              <AlertTriangle className="w-4 h-4" /> {t('gym.revenue.classDeactivationPenalties')}
            </p>
            <p className="text-xs text-red-600 mt-1">
              {fmt.egp(penaltyBalance)} owed for late class deactivations (within 2 hours of start).
            </p>
          </Card>
        )}

        {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title={t('gym.revenue.deactivationPenalties')} />}

        {loading || !revenue ? <SkeletonStats tiles={4} /> : (
          <>
            <Card className="!bg-brand-fill text-on-fill">
              <p className="text-xs font-semibold uppercase opacity-90">{t('gym.revenue.total')}</p>
              <p className="text-3xl font-bold mt-1">{fmt.egp(revenue.totalRevenue)}</p>
            </Card>

            <div className="grid grid-cols-2 gap-3">
              <StatCard label={t('nav.members')} value={fmt.egp(revenue.membershipRevenue)} />
              <StatCard label={t('nav.classes')} value={fmt.egp(revenue.classRevenue)} />
              <StatCard label={t('gym.revenue.penaltyReceipts')} value={fmt.egp(revenue.penaltyReceipts)} />
              <StatCard label={t('gym.revenue.coachShare')} value={fmt.egp(revenue.coachRevenueShare)} />
            </div>

            <Card>
              <p className="font-semibold text-ink-900 mb-2">{t('coach.earnings.trend')}</p>
              <LineChart points={revenue.trend.map(p => ({ label: fmt.trendLabel(p.label), value: p.amount }))}
                format={v => t('common.currency.egp', { amount: v })} />
            </Card>

            <ExportPdfButton load={() => gymsApi.exportRevenue(profileId!, period)}
              filename={`revenue-${period.toLowerCase()}.pdf`} />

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
        )}
      </div>
    </div>
  )
}
