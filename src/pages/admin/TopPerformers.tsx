import { useEffect, useState } from 'react'
import { Trophy } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { StarRating } from '../../components/StarRating'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { adminReportingApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { TopCoachResponse, TopGymResponse, TopPerformersResponse } from '../../types'

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

type Tab = 'coaches' | 'gyms'

function CoachRow({ c, rank, byRevenue }: { c: TopCoachResponse; rank: number; byRevenue: boolean }) {
  return (
    <Card className="flex items-center justify-between">
      <div className="flex items-center gap-3">
        <span className="text-ink-400 font-bold w-5">#{rank}</span>
        <div>
          <p className="font-semibold text-ink-900">{c.fullName}</p>
          {c.ratingCount > 0 && (
            <div className="flex items-center gap-1 mt-0.5">
              <StarRating value={c.averageRating ?? 0} size={12} />
              <span className="text-xs text-ink-400">({c.ratingCount})</span>
            </div>
          )}
        </div>
      </div>
      <span className={`text-sm font-semibold ${byRevenue ? 'text-teal-700' : 'text-ink-700'}`}>
        {byRevenue ? formatEGP(c.revenue) : (c.averageRating?.toFixed(1) ?? '—')}
      </span>
    </Card>
  )
}

function GymRow({ g, rank, byRevenue }: { g: TopGymResponse; rank: number; byRevenue: boolean }) {
  return (
    <Card className="flex items-center justify-between">
      <div className="flex items-center gap-3">
        <span className="text-ink-400 font-bold w-5">#{rank}</span>
        <div>
          <p className="font-semibold text-ink-900">{g.businessName}</p>
          {g.ratingCount > 0 && (
            <div className="flex items-center gap-1 mt-0.5">
              <StarRating value={g.averageRating ?? 0} size={12} />
              <span className="text-xs text-ink-400">({g.ratingCount})</span>
            </div>
          )}
        </div>
      </div>
      <span className={`text-sm font-semibold ${byRevenue ? 'text-teal-700' : 'text-ink-700'}`}>
        {byRevenue ? formatEGP(g.revenue) : (g.averageRating?.toFixed(1) ?? '—')}
      </span>
    </Card>
  )
}

/** US-32b — admin's rankings of top coaches/gyms by all-time revenue and by rating. */
export function AdminTopPerformers() {
  const [tab, setTab] = useState<Tab>('coaches')
  const [data, setData] = useState<TopPerformersResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    adminReportingApi.getTopPerformers().then(setData)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load the rankings.'))
      .finally(() => setLoading(false))
  }, [reloadKey])

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (loading || !data) return (
    <div>
      <TopHeader title="Top Performers" subtitle="All-time rankings by revenue and rating" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Top Performers" subtitle="All-time rankings by revenue and rating" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-4">
          {(['coaches', 'gyms'] as Tab[]).map(t => (
            <button key={t} onClick={() => setTab(t)}
              className={`flex-1 py-2 text-sm font-semibold rounded-full transition-colors ${
                tab === t ? 'bg-teal-600 text-white' : 'text-ink-600'
              }`}>
              {t.charAt(0).toUpperCase() + t.slice(1)}
            </button>
          ))}
        </div>

        {tab === 'coaches' ? (
          <div className="space-y-6">
            <div>
              <p className="font-bold text-ink-900 mb-2 inline-flex items-center gap-1.5">
                <Trophy className="w-4 h-4 text-teal-600" /> By Revenue
              </p>
              <div className="space-y-2">
                {data.topCoachesByRevenue.map((c, i) => (
                  <CoachRow key={c.coachProfileId} c={c} rank={i + 1} byRevenue />
                ))}
              </div>
            </div>
            <div>
              <p className="font-bold text-ink-900 mb-2 inline-flex items-center gap-1.5">
                <Trophy className="w-4 h-4 text-amber-500" /> By Rating
              </p>
              <div className="space-y-2">
                {data.topCoachesByRating.map((c, i) => (
                  <CoachRow key={c.coachProfileId} c={c} rank={i + 1} byRevenue={false} />
                ))}
              </div>
            </div>
          </div>
        ) : (
          <div className="space-y-6">
            <div>
              <p className="font-bold text-ink-900 mb-2 inline-flex items-center gap-1.5">
                <Trophy className="w-4 h-4 text-teal-600" /> By Revenue
              </p>
              <div className="space-y-2">
                {data.topGymsByRevenue.map((g, i) => (
                  <GymRow key={g.gymId} g={g} rank={i + 1} byRevenue />
                ))}
              </div>
            </div>
            <div>
              <p className="font-bold text-ink-900 mb-2 inline-flex items-center gap-1.5">
                <Trophy className="w-4 h-4 text-amber-500" /> By Rating
              </p>
              <div className="space-y-2">
                {data.topGymsByRating.map((g, i) => (
                  <GymRow key={g.gymId} g={g} rank={i + 1} byRevenue={false} />
                ))}
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
