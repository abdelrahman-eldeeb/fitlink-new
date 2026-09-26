import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Dumbbell, Building2, Sparkles, SlidersHorizontal } from 'lucide-react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { StarIcon } from '../../components/Icons'
import { VerifiedBadge } from '../../components/VerifiedBadge'
import { SkeletonList } from '../../components/Skeleton'
import { VenueImage } from '../../components/VenueImage'
import { VenueCard } from '../../components/VenueCard'
import { Leaderboard } from '../../components/Leaderboard'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { specialtiesApi } from '../../api/specialties'
import { sessionCountOptionsApi } from '../../api/sessionCountOptions'
import { sessionTypesApi } from '../../api/sessionTypes'
import { leaderboardsApi, type LeaderboardsResponse } from '../../api/leaderboards'
import type { CoachProfileResponse, GymResponse, Specialty, SessionCountOption, SessionTypeResponse } from '../../types'

type Tab = 'coaches' | 'gyms'
type PackageFilter = 'ANY' | 'TIME_BASED' | 'SESSION_COUNT' | 'INDIVIDUAL_SESSION'

/* months is the interpolation value, not a pre-built label — Arabic needs
   three plural forms where English needs one. */
const DURATION_OPTIONS: { months: number; days: number }[] = [
  { months: 1, days: 30 },
  { months: 3, days: 90 },
  { months: 6, days: 180 },
  { months: 12, days: 365 },
]

function CoachCard({ c, onClick }: { c: CoachProfileResponse; onClick: () => void }) {
  const { t } = useTranslation()
  return (
    <button onClick={onClick} className="w-full text-start group">
      <VenueImage
        name={c.fullName}
        image={c.photoImage}
        aspect="16/9"
        className="transition-transform duration-200 group-active:scale-[0.99]"
      >
        {c.ratingCount > 0 && (
          <span className="absolute top-2.5 start-2.5 inline-flex items-center gap-1
                           rounded-lg bg-black/60 backdrop-blur-sm px-2 py-1">
            <StarIcon size={11} />
            <span className="text-[11px] font-semibold text-white">
              {(c.averageRating ?? 0).toFixed(1)}
            </span>
            <span className="text-[11px] text-white/90">({c.ratingCount})</span>
          </span>
        )}
        {c.offersOnline && (
          <span className="absolute top-2.5 end-2.5 rounded-lg bg-surface px-2 py-1
                           text-[10px] font-bold uppercase tracking-wide text-ink-900">
            {t('deliveryMode.online')}
          </span>
        )}
      </VenueImage>

      <div className="pt-2.5">
        <div className="flex items-center gap-1.5">
          <p className="font-semibold text-ink-900 truncate">{c.fullName}</p>
          {c.isVerifiedTopCoach && <VerifiedBadge />}
        </div>
        {c.specialtyNames.length > 0 && (
          <p className="text-xs text-ink-600 mt-1 truncate">{c.specialtyNames.join(' · ')}</p>
        )}
        <p className="text-xs text-ink-400 mt-0.5">{c.city}</p>
      </div>
    </button>
  )
}

export function ClientExplore() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { profileId } = useAuth()
  const [searchParams, setSearchParams] = useSearchParams()
  const [tab, setTab] = useState<Tab>(searchParams.get('tab') === 'gyms' ? 'gyms' : 'coaches')

  // Keep the URL in sync with the selected tab so browsing back from a gym/
  // coach's profile restores the tab the client was actually on, instead of
  // always resetting to the Coaches default.
  function selectTab(t: Tab) {
    setTab(t)
    setSearchParams(t === 'gyms' ? { tab: 'gyms' } : {})
  }

  // Shared search bar — name only now; city moved into each tab's Refine panel.
  const [search, setSearch] = useState('')

  const [gyms, setGyms] = useState<GymResponse[]>([])
  const [loading, setLoading] = useState(false)
  const [showGymRefine, setShowGymRefine] = useState(false)
  const [gymCity, setGymCity] = useState('')
  const [gymMinRating, setGymMinRating] = useState<number | ''>('')
  const [gymClassTypeId, setGymClassTypeId] = useState<number | null>(null)
  const [gymClassTypes, setGymClassTypes] = useState<SessionTypeResponse[]>([])

  // Refine — every coach search/filter criterion lives here. Text search
  // stays a hard filter; rating/package criteria rank results
  // closest-to-farthest instead of excluding non-matches outright.
  const [showRefine, setShowRefine] = useState(false)
  const [city, setCity] = useState('')
  const [minRating, setMinRating] = useState<number | ''>('')
  const [availableOnly, setAvailableOnly] = useState(searchParams.get('bookable') === '1')
  const [specialtyId, setSpecialtyId] = useState<number | null>(null)
  const [onlineOnly, setOnlineOnly] = useState(false)
  const [specialties, setSpecialties] = useState<Specialty[]>([])

  // Packages — desired duration, session count, or a single individual
  // session; picking one reveals a price range scoped to that selection,
  // and the closest-matching coaches for it rank first.
  /* Home's "Book a session" / "Book a class" buttons arrive here with a filter
     already applied, so every result is something the client can actually book
     rather than a list they have to narrow themselves. Both are dismissible —
     an invisible filter is worse than no filter. */
  const [bookableOnly, setBookableOnly] = useState(searchParams.get('bookable') === '1')
  const [withClassesOnly, setWithClassesOnly] = useState(searchParams.get('withClasses') === '1')

  const [packageFilter, setPackageFilter] = useState<PackageFilter>(
    searchParams.get('bookable') === '1' ? 'INDIVIDUAL_SESSION' : 'ANY')
  const [packageDays, setPackageDays] = useState<number | null>(null)
  const [packageSessionCount, setPackageSessionCount] = useState<number | null>(null)
  const [packageMinPrice, setPackageMinPrice] = useState('')
  const [packageMaxPrice, setPackageMaxPrice] = useState('')
  const [sessionCountOptions, setSessionCountOptions] = useState<SessionCountOption[]>([])

  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [loadingCoaches, setLoadingCoaches] = useState(false)

  // Top coaches / top gyms. Until the server switches them on it answers
  // enabled: false and nothing renders — Explore looks exactly as before.
  const [leaderboards, setLeaderboards] = useState<LeaderboardsResponse | null>(null)

  // Load specialties + session-count options + gym class types once for the Refine controls
  useEffect(() => {
    leaderboardsApi.get().then(setLeaderboards).catch(() => { /* no boards is a fine Explore */ })
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
    sessionCountOptionsApi.listActive().then(setSessionCountOptions).catch(() => {})
    sessionTypesApi.listActive('GYM').then(setGymClassTypes).catch(() => {})
  }, [])

  // Single ranked coach search — every Refine criterion (plus the name
  // search box) feeds this one call, closest-to-farthest.
  useEffect(() => {
    if (tab !== 'coaches' || !profileId) return
    const id = setTimeout(runRecommend, 300) // 300ms debounce
    return () => clearTimeout(id)
  }, [tab, profileId, search, city, specialtyId, onlineOnly, minRating,
      availableOnly, packageFilter, packageDays, packageSessionCount, packageMinPrice, packageMaxPrice])

  // Gyms tab has its own Refine: rating, city, and class type offered.
  useEffect(() => {
    if (tab !== 'gyms') return
    const id = setTimeout(runGymSearch, 300)
    return () => clearTimeout(id)
  }, [tab, search, gymCity, gymMinRating, gymClassTypeId, withClassesOnly])

  async function runRecommend() {
    if (!profileId) return
    setLoadingCoaches(true)
    try {
      const results = await coachesApi.recommend({
        clientProfileId: profileId,
        search,
        city,
        specialtyId,
        onlineOnly,
        minRating: minRating === '' ? null : minRating,
        availableOnly,
        packageType: packageFilter === 'ANY' ? null : packageFilter,
        packageValue: packageFilter === 'TIME_BASED' ? packageDays
          : packageFilter === 'SESSION_COUNT' ? packageSessionCount
          : null,
        packageMinPrice: packageFilter !== 'ANY' && packageMinPrice ? Number(packageMinPrice) : null,
        packageMaxPrice: packageFilter !== 'ANY' && packageMaxPrice ? Number(packageMaxPrice) : null,
      })
      setCoaches(results)
    } catch {
      // silently ignore — section just stays empty
    } finally {
      setLoadingCoaches(false)
    }
  }

  async function runGymSearch() {
    setLoading(true)
    try {
      const results = await gymsApi.search({ search, city: gymCity, classTypeId: gymClassTypeId })
      // Minimum rating is a hard cutoff here too — gyms below the chosen
      // rating are excluded entirely, not just ranked lower.
      let filtered = gymMinRating === '' ? results : results.filter(g => (g.averageRating ?? 0) >= gymMinRating)

      // "Has classes" isn't a field on a gym, so it's derived: pull the upcoming
      // class feed and keep the gyms that appear in it.
      if (withClassesOnly) {
        const classes = await schedulesApi.listUpcomingAcrossGyms(200).catch(() => [])
        const gymIdsWithClasses = new Set(classes.map(c => c.gymId).filter(Boolean))
        filtered = filtered.filter(g => gymIdsWithClasses.has(g.id))
      }
      setGyms(filtered)
    } catch {
      // silently ignore errors — empty list is safe
    } finally {
      setLoading(false)
    }
  }

  return (
    <div>
      <TopHeader title={t('nav.explore')} showBack={false} />
      <div className="px-5 space-y-4">

        {/* Tab toggle */}
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full">
          {/* `tab` shadows nothing here — the outer state is also `tab`, so the loop
              variable is renamed to keep the translator reachable. */}
          {(['coaches', 'gyms'] as Tab[]).map(tabKey => (
            <button
              key={tabKey}
              onClick={() => selectTab(tabKey)}
              className={`flex-1 py-2 text-sm font-semibold rounded-full transition-colors ${
                tab === tabKey
                  ? 'bg-brand-fill text-on-fill'
                  : 'text-ink-600'
              }`}
            >
              {t(`client.explore.tab.${tabKey}`)}
            </button>
          ))}
        </div>

        {/* Search bar — name only, case-insensitive; city lives in Refine */}
        <input
          type="text"
          value={search}
          onChange={e => setSearch(e.target.value)}
          placeholder={t(tab === 'coaches' ? 'client.explore.coachNamePlaceholder' : 'client.explore.gymNamePlaceholder')}
          aria-label={t(tab === 'coaches' ? 'client.explore.coachNamePlaceholder' : 'client.explore.gymNamePlaceholder')}
          className="w-full h-11 px-4 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand"
        />

        {tab === 'coaches' && leaderboards?.enabled && (
          <Leaderboard kind="coaches" entries={leaderboards.coaches} />
        )}

        {tab === 'gyms' && leaderboards?.enabled && (
          <Leaderboard kind="gyms" entries={leaderboards.gyms} />
        )}

        {tab === 'coaches' && profileId && (
          <div>
            <div className="flex items-center justify-between mb-2">
              <p className="font-semibold text-ink-900 inline-flex items-center gap-1.5">
                <Sparkles className="w-4 h-4 text-brand" /> {t('client.explore.recommended')}
              </p>
              <button onClick={() => setShowRefine(v => !v)}
                className="text-xs text-brand font-semibold inline-flex items-center gap-1 py-2 -my-2">
                <SlidersHorizontal className="w-3.5 h-3.5" /> {t('client.explore.refine')}
              </button>
            </div>

            {bookableOnly && (
              <FilterChip
                label={t('client.explore.bookableChip')}
                onClear={() => { setBookableOnly(false); setPackageFilter('ANY'); setAvailableOnly(false) }}
              />
            )}

            {showRefine && (
              <Card className="mb-3 space-y-4">
                <div>
                  <p className="text-xs font-medium text-ink-600 mb-1">{t('auth.field.city')}</p>
                  <input type="text" value={city} onChange={e => setCity(e.target.value)}
                    placeholder="e.g. Alexandria"
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>

                <div>
                  <p className="text-xs font-medium text-ink-600 mb-1">{t('gym.browseCoaches.minRating')}</p>
                  <div className="flex gap-2">
                    {[0, 3, 4, 4.5].map(r => (
                      <button key={r} onClick={() => setMinRating(r === 0 ? '' : r)}
                        className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                          (minRating === '' ? 0 : minRating) === r
                            ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                        }`}>
                        {r === 0 ? t('filters.anyRating') : `${r}+ ★`}
                      </button>
                    ))}
                  </div>
                </div>

                <label className="flex items-center gap-2 text-sm text-ink-700">
                  <input type="checkbox" checked={availableOnly}
                    onChange={e => setAvailableOnly(e.target.checked)} className="accent-brand-fill" />
                  {t('gym.browseCoaches.openSlotsOnly')}
                </label>

                <div className="flex gap-2 items-center">
                  <select
                    value={specialtyId ?? ''}
                    onChange={e => setSpecialtyId(e.target.value ? Number(e.target.value) : null)}
                    className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand"
                  >
                    <option value="">{t('gym.browseCoaches.anySpecialty')}</option>
                    {specialties.map(s => (
                      <option key={s.id} value={s.id}>{s.name}</option>
                    ))}
                  </select>

                  <label className="flex items-center gap-2 text-sm text-ink-700 whitespace-nowrap">
                    <input
                      type="checkbox"
                      checked={onlineOnly}
                      onChange={e => setOnlineOnly(e.target.checked)}
                      className="accent-brand-fill"
                    />
                    {t('deliveryMode.online')}
                  </label>
                </div>

                <div className="pt-1 border-t border-ink-100">
                  <p className="text-xs font-medium text-ink-600 mb-1 mt-3">{t('coach.availability.packages')}</p>
                  <div className="flex gap-2 mb-2 flex-wrap">
                    {(['ANY', 'TIME_BASED', 'SESSION_COUNT', 'INDIVIDUAL_SESSION'] as PackageFilter[]).map(f => (
                      <button key={f} onClick={() => setPackageFilter(f)}
                        className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                          packageFilter === f
                            ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                        }`}>
                        {t(`client.explore.packageFilter.${f}`)}
                      </button>
                    ))}
                  </div>

                  {packageFilter === 'TIME_BASED' && (
                    <div className="flex gap-2 flex-wrap mb-3">
                      {DURATION_OPTIONS.map(d => (
                        <button key={d.days} onClick={() => setPackageDays(d.days)}
                          className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                            packageDays === d.days
                              ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                          }`}>
                          {t('client.explore.months', { count: d.months })}
                        </button>
                      ))}
                    </div>
                  )}

                  {packageFilter === 'SESSION_COUNT' && (
                    <div className="flex gap-2 flex-wrap mb-3">
                      {sessionCountOptions.map(o => (
                        <button key={o.id} onClick={() => setPackageSessionCount(o.sessionCount)}
                          className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                            packageSessionCount === o.sessionCount
                              ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                          }`}>
                          {o.sessionCount}
                        </button>
                      ))}
                    </div>
                  )}

                  {/* Price range appears once a package option is picked, scoped to
                      that selection: this package's price, or the individual-session price. */}
                  {packageFilter !== 'ANY' && (
                    <div className="flex gap-2">
                      <input type="number" min={0} placeholder={t('client.explore.minPrice')} value={packageMinPrice}
                        onChange={e => setPackageMinPrice(e.target.value)}
                        className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                      <input type="number" min={0} placeholder={t('client.explore.maxPrice')} value={packageMaxPrice}
                        onChange={e => setPackageMaxPrice(e.target.value)}
                        className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                    </div>
                  )}
                </div>
              </Card>
            )}

            {loadingCoaches ? (
              <SkeletonList rows={3} />
            ) : coaches.length === 0 ? (
              <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title={t('gym.browseCoaches.empty')}
                description={t('client.explore.tryDifferent')}
                action={{ label: t('coach.clearFilters'), onClick: () => {
                  setSearch(''); setCity(''); setMinRating(''); setAvailableOnly(false)
                  setSpecialtyId(null); setOnlineOnly(false); setPackageFilter('ANY')
                  setPackageDays(null); setPackageSessionCount(null)
                  setPackageMinPrice(''); setPackageMaxPrice('')
                } }} />
            ) : (
              <div className="space-y-3">
                {coaches.map(c => (
                  <CoachCard key={c.id} c={c} onClick={() => navigate(`/client/coach/${c.id}`)} />
                ))}
              </div>
            )}
          </div>
        )}

        {tab === 'gyms' && (
          <div>
            <button onClick={() => setShowGymRefine(v => !v)}
              className="-mt-2 mb-1 py-2 text-xs text-brand font-semibold inline-flex items-center gap-1">
              <SlidersHorizontal className="w-3.5 h-3.5" /> {t('client.explore.refine')}
            </button>

            {showGymRefine && (
              <Card className="mb-3 space-y-4">
                <div>
                  <p className="text-xs font-medium text-ink-600 mb-1">{t('auth.field.city')}</p>
                  <input type="text" value={gymCity} onChange={e => setGymCity(e.target.value)}
                    placeholder="e.g. Alexandria"
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>

                <div>
                  <p className="text-xs font-medium text-ink-600 mb-1">{t('gym.browseCoaches.minRating')}</p>
                  <div className="flex gap-2">
                    {[0, 3, 4, 4.5].map(r => (
                      <button key={r} onClick={() => setGymMinRating(r === 0 ? '' : r)}
                        className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                          (gymMinRating === '' ? 0 : gymMinRating) === r
                            ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                        }`}>
                        {r === 0 ? t('filters.anyRating') : `${r}+ ★`}
                      </button>
                    ))}
                  </div>
                </div>

                <div>
                  <p className="text-xs font-medium text-ink-600 mb-1">{t('client.explore.classType')}</p>
                  <select
                    value={gymClassTypeId ?? ''}
                    onChange={e => setGymClassTypeId(e.target.value ? Number(e.target.value) : null)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand"
                  >
                    <option value="">{t('client.explore.anyClassType')}</option>
                    {gymClassTypes.map(t => (
                      <option key={t.id} value={t.id}>{t.name}</option>
                    ))}
                  </select>
                </div>
              </Card>
            )}

            {withClassesOnly && (
              <FilterChip
                label={t('client.explore.withClassesChip')}
                onClear={() => setWithClassesOnly(false)}
              />
            )}

            {loading ? (
              <SkeletonList rows={3} />
            ) : gyms.length === 0 ? (
              <EmptyState icon={<Building2 className="w-6 h-6 text-brand" />} title={t('client.explore.noGyms')}
                description={t('client.explore.tryDifferent')}
                action={{ label: t('coach.clearFilters'), onClick: () => {
                  setSearch(''); setGymCity(''); setGymMinRating(''); setGymClassTypeId(null)
                } }} />
            ) : (
              <div className="space-y-5">
                {gyms.map(g => (
                  <VenueCard
                    key={g.id}
                    variant="full"
                    to={`/client/gym/${g.id}`}
                    name={g.businessName}
                    image={g.coverImage}
                    meta={g.area ?? undefined}
                    location={g.city}
                    rating={g.averageRating != null ? Number(g.averageRating) : null}
                    ratingCount={g.ratingCount}
                  />
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  )
}

/** A filter the user didn't set themselves, arriving from Home. Shown so the
 *  shortened result list is explained, and clearable so they aren't stuck in it. */
function FilterChip({ label, onClear }: { label: string; onClear: () => void }) {
  return (
    <div className="flex items-center gap-2 mb-3">
      <span className="inline-flex items-center gap-1.5 rounded-pill bg-surface-tint-1 border
                       border-border-brand-subtle ps-3 pe-1 h-9 text-xs font-semibold text-brand">
        {label}
        <button
          onClick={onClear}
          aria-label={`Clear filter: ${label}`}
          className="w-7 h-7 rounded-full flex items-center justify-center text-brand"
        >
          ×
        </button>
      </span>
    </div>
  )
}
