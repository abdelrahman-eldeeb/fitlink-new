import { useEffect, useState } from 'react'
import { Download, Gift, AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { Card } from '../../components/Card'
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

const PERIODS: { value: ReportPeriod; label: string }[] = [
  { value: 'DAY', label: 'Day' },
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
      <p className="text-xl font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}

/** US-30a/US-31 — a gym's revenue breakdown by membership/class/penalty
 *  income, plus its cut of affiliated coaches' session payments, with a
 *  PDF export. */
export function GymRevenue() {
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
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load revenue.'))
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
      <TopHeader title="Revenue" subtitle="Your gym's income breakdown" showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        {/* Cash owed to this gym: its own classes, plus sessions run by the
            coaches affiliated to it — that money changes hands at the desk. */}
        {profileId && (
          <>
            <PendingCashPayments
              title="Pending class payments"
              load={() => cashPaymentsApi.pendingClassesForGym(profileId)}
            />
            <PendingCashPayments
              title="Pending session payments"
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
              {p.label}
            </button>
          ))}
        </div>

        {penaltyBalance != null && penaltyBalance < 0 && (
          <Card className="border border-red-100 bg-red-50">
            <p className="font-semibold text-red-700 inline-flex items-center gap-1.5">
              <AlertTriangle className="w-4 h-4" /> Class Deactivation Penalties
            </p>
            <p className="text-xs text-red-600 mt-1">
              {formatEGP(penaltyBalance)} owed for late class deactivations (within 2 hours of start).
            </p>
          </Card>
        )}

        {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title="Deactivation Penalties" />}

        {loading || !revenue ? <SkeletonStats tiles={4} /> : (
          <>
            <Card className="!bg-brand-fill text-on-fill">
              <p className="text-xs font-semibold uppercase opacity-80">Total revenue</p>
              <p className="text-3xl font-bold mt-1">{formatEGP(revenue.totalRevenue)}</p>
            </Card>

            <div className="grid grid-cols-2 gap-3">
              <StatCard label="Memberships" value={formatEGP(revenue.membershipRevenue)} />
              <StatCard label="Classes" value={formatEGP(revenue.classRevenue)} />
              <StatCard label="Penalty receipts" value={formatEGP(revenue.penaltyReceipts)} />
              <StatCard label="Coach session share" value={formatEGP(revenue.coachSessionRevenueShare)} />
            </div>

            <Card>
              <p className="font-semibold text-ink-900 mb-2">Trend</p>
              <LineChart points={revenue.trend.map(t => ({ label: t.label, value: t.amount }))} unit=" EGP" />
            </Card>

            <a href={gymsApi.revenueExportUrl(profileId!, period)} target="_blank" rel="noreferrer"
              className="w-full h-11 rounded-pill bg-ink-900 text-surface text-sm font-semibold
                         flex items-center justify-center gap-2">
              <Download className="w-4 h-4" /> Export PDF
            </a>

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
        )}
      </div>
    </div>
  )
}
