import { useEffect, useState } from 'react'
import { Dumbbell, Building2 } from 'lucide-react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
import { VerifiedBadge } from '../../components/VerifiedBadge'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import type { CoachProfileResponse, GymResponse, Specialty } from '../../types'

type Tab = 'coaches' | 'gyms'

export function ClientExplore() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [tab, setTab] = useState<Tab>(searchParams.get('tab') === 'gyms' ? 'gyms' : 'coaches')

  // Keep the URL in sync with the selected tab so browsing back from a gym/
  // coach's profile restores the tab the client was actually on, instead of
  // always resetting to the Coaches default.
  function selectTab(t: Tab) {
    setTab(t)
    setSearchParams(t === 'gyms' ? { tab: 'gyms' } : {})
  }

  // Shared search bar — matches name OR city
  const [search, setSearch] = useState('')

  // Coaches-only filters
  const [specialtyId, setSpecialtyId] = useState<number | null>(null)
  const [onlineOnly, setOnlineOnly] = useState(false)
  const [specialties, setSpecialties] = useState<Specialty[]>([])

  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [gyms, setGyms] = useState<GymResponse[]>([])
  const [loading, setLoading] = useState(false)

  // Load specialties once for the coach filter dropdown
  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  // Re-run search whenever query or filters change
  useEffect(() => {
    const id = setTimeout(runSearch, 300) // 300ms debounce
    return () => clearTimeout(id)
  }, [tab, search, specialtyId, onlineOnly])

  async function runSearch() {
    setLoading(true)
    try {
      if (tab === 'coaches') {
        const results = await coachesApi.search({ search, specialtyId, onlineOnly })
        setCoaches(results)
      } else {
        const results = await gymsApi.search(search)
        setGyms(results)
      }
    } catch {
      // silently ignore errors — empty list is safe
    } finally {
      setLoading(false)
    }
  }

  return (
    <div>
      <TopHeader title="Explore" showBack={false} />
      <div className="px-5 space-y-4">

        {/* Tab toggle */}
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full">
          {(['coaches', 'gyms'] as Tab[]).map(t => (
            <button
              key={t}
              onClick={() => selectTab(t)}
              className={`flex-1 py-2 text-sm font-semibold rounded-full transition-colors ${
                tab === t
                  ? 'bg-teal-600 text-white'
                  : 'text-ink-600'
              }`}
            >
              {t.charAt(0).toUpperCase() + t.slice(1)}
            </button>
          ))}
        </div>

        {/* Search bar — name OR city, case-insensitive */}
        <input
          type="text"
          value={search}
          onChange={e => setSearch(e.target.value)}
          placeholder={tab === 'coaches' ? 'Name or city…' : 'Gym name or city…'}
          className="w-full h-11 px-4 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500"
        />

        {/* Coach-only filters */}
        {tab === 'coaches' && (
          <div className="flex gap-2 items-center">
            <select
              value={specialtyId ?? ''}
              onChange={e => setSpecialtyId(e.target.value ? Number(e.target.value) : null)}
              className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm bg-white outline-none focus:border-teal-500"
            >
              <option value="">Any specialty</option>
              {specialties.map(s => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </select>

            <label className="flex items-center gap-2 text-sm text-ink-700 whitespace-nowrap">
              <input
                type="checkbox"
                checked={onlineOnly}
                onChange={e => setOnlineOnly(e.target.checked)}
                className="accent-teal-600"
              />
              Online only
            </label>
          </div>
        )}

        {/* Results */}
        {loading ? (
          <Spinner />
        ) : tab === 'coaches' ? (
          coaches.length === 0 ? (
            <EmptyState icon={<Dumbbell className="w-6 h-6 text-teal-600" />} title="No coaches found" description="Try a different name or city." />
          ) : (
            <div className="space-y-3">
              {coaches.map(c => (
                <Card
                  key={c.id}
                  className="cursor-pointer hover:shadow-card-md transition-shadow"
                  onClick={() => navigate(`/client/coach/${c.id}`)}
                >
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-full bg-teal-100 flex items-center justify-center
                                    text-sm font-bold text-teal-700 flex-shrink-0">
                      {c.fullName.charAt(0)}
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-1.5 flex-wrap">
                        <p className="font-semibold text-ink-900 truncate">{c.fullName}</p>
                        {c.isVerifiedTopCoach && <VerifiedBadge />}
                      </div>
                      {c.ratingCount > 0 && (
                        <div className="flex items-center gap-1 mt-0.5">
                          <StarRating value={c.averageRating ?? 0} size={12} />
                          <span className="text-xs text-ink-400">({c.ratingCount})</span>
                        </div>
                      )}
                      {c.specialtyNames.length > 0 && (
                        <p className="text-xs text-ink-500 truncate">
                          {c.specialtyNames.join(', ')}
                        </p>
                      )}
                      <p className="text-xs text-ink-400">
                        {c.city}
                        {c.offersOnline && ' · Online available'}
                      </p>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )
        ) : (
          gyms.length === 0 ? (
            <EmptyState icon={<Building2 className="w-6 h-6 text-teal-600" />} title="No gyms found" description="Try a different name or city." />
          ) : (
            <div className="space-y-3">
              {gyms.map(g => (
                <Card
                  key={g.id}
                  className="cursor-pointer hover:shadow-card-md transition-shadow"
                  onClick={() => navigate(`/client/gym/${g.id}`)}
                >
                  <p className="font-semibold text-ink-900">{g.businessName}</p>
                  <p className="text-sm text-ink-500">{g.city}</p>
                </Card>
              ))}
            </div>
          )
        )}
      </div>
    </div>
  )
}
