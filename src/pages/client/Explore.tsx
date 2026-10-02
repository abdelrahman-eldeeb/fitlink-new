import { useEffect, useMemo, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import {
  Building2, CalendarCheck, ChevronDown, ChevronRight, Dumbbell, Layers, List, Map as MapIcon,
  MapPin, Navigation, Package, Search, SlidersHorizontal, Star, User, X,
} from 'lucide-react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Card } from '../../components/Card'
import { Dialog } from '../../components/Dialog'
import { EmptyState } from '../../components/EmptyState'
import { StarIcon } from '../../components/Icons'
import { VerifiedBadge } from '../../components/VerifiedBadge'
import { SkeletonList } from '../../components/Skeleton'
import { VenueImage } from '../../components/VenueImage'
import { Leaderboard } from '../../components/Leaderboard'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { specialtiesApi } from '../../api/specialties'
import { sessionCountOptionsApi } from '../../api/sessionCountOptions'
import { sessionTypesApi } from '../../api/sessionTypes'
import { leaderboardsApi, type LeaderboardsResponse } from '../../api/leaderboards'
import { useCurrentLocation } from '../../lib/useCurrentLocation'
import { useFormat } from '../../lib/format'
import { toMarkers } from '../../lib/mapMarkers'
import { ProviderMap } from '../../components/map/ProviderMap'
import { Button } from '../../components/Button'
import type { CoachProfileResponse, GymResponse, NearbyParams, Specialty, SessionCountOption, SessionTypeResponse } from '../../types'

type Tab = 'coaches' | 'gyms'
type View = 'list' | 'map'
type PackageFilter = 'ANY' | 'TIME_BASED' | 'SESSION_COUNT' | 'INDIVIDUAL_SESSION'
type Format = 'ANY' | 'ONLINE' | 'IN_PERSON'
/** The Explore carousel's shortcuts that reshape the list. "Near you" is not
 *  one — it opens the current tab's map instead. */
type Category = 'top' | 'today' | 'new'

/* months is the interpolation value, not a pre-built label — Arabic needs
   three plural forms where English needs one. */
const DURATION_OPTIONS: { months: number; days: number }[] = [
  { months: 1, days: 30 },
  { months: 3, days: 90 },
  { months: 6, days: 180 },
  { months: 12, days: 365 },
]

/** The specialties the filter sheet leads with, matched by name against the
 *  live list (any the platform doesn't have are skipped, the rest follow). */
const LEAD_SPECIALTIES = ['strength', 'padel', 'yoga', 'boxing', 'hiit', 'mobility', 'weight loss', 'rehabilitation']
const SPECIALTIES_SHOWN = 8

/** How many recommendations show before "See all". */
const RECOMMENDED_SHOWN = 6

const CATEGORIES: Record<Tab, { key: 'near' | Category; image: string }[]> = {
  coaches: [
    { key: 'near', image: '/img/explore-available.jpg' },
    { key: 'top', image: '/img/explore-top.jpg' },
    { key: 'today', image: '/img/explore-today.jpg' },
    { key: 'new', image: '/img/explore-new.jpg' },
  ],
  gyms: [
    { key: 'near', image: '/img/explore-near.jpg' },
    { key: 'top', image: '/img/explore-gym-top.jpg' },
  ],
}

/** Gym "Top Rated": the same 4.5 bar the card promises. */
const TOP_GYM_RATING = 4.5

export function ClientExplore() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { profileId } = useAuth()
  const [searchParams, setSearchParams] = useSearchParams()
  const [tab, setTab] = useState<Tab>(searchParams.get('tab') === 'gyms' ? 'gyms' : 'coaches')
  const fmt = useFormat()

  // The custom header replaces TopHeader, which used to name the tab.
  useEffect(() => {
    document.title = `${t('nav.explore')} · FitLink`
    return () => { document.title = 'FitLink' }
  }, [t])

  /* Location: the same current position Home uses, sent as search input.
     The list and the map below are one result set from one request. */
  const location = useCurrentLocation()
  const [view, setView] = useState<View>('list')
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [nearestFirst, setNearestFirst] = useState(true)

  function nearParams(): NearbyParams | null {
    if (!location.point) return null
    return { ...location.point, radiusKm: null, sort: nearestFirst ? 'distance' : null }
  }

  // Keep the URL in sync with the selected tab so browsing back from a gym/
  // coach's profile restores the tab the client was actually on, instead of
  // always resetting to the Coaches default.
  function selectTab(next: Tab) {
    setTab(next)
    setSelectedId(null)
    setCategory(null)
    setShowAllRecommended(false)
    setSearchParams(next === 'gyms' ? { tab: 'gyms' } : {})
  }

  const [search, setSearch] = useState('')
  const [showFilters, setShowFilters] = useState(false)
  const [category, setCategory] = useState<Category | null>(null)
  const [showAllCategories, setShowAllCategories] = useState(false)
  const [showAllRecommended, setShowAllRecommended] = useState(false)

  const [gyms, setGyms] = useState<GymResponse[]>([])
  const [loading, setLoading] = useState(false)
  const [gymMinRating, setGymMinRating] = useState<number | ''>('')
  const [gymClassTypeId, setGymClassTypeId] = useState<number | null>(null)
  const [gymClassTypes, setGymClassTypes] = useState<SessionTypeResponse[]>([])
  // The classes each gym actually runs, for the gym cards' tags.
  const [classNamesByGym, setClassNamesByGym] = useState<Map<number, string[]>>(new Map())

  // Coach filters. Text search stays a hard filter; rating/package criteria
  // rank results closest-to-farthest instead of excluding non-matches outright.
  const [minRating, setMinRating] = useState<number | ''>('')
  const [availableOnly, setAvailableOnly] = useState(searchParams.get('bookable') === '1')
  const [specialtyId, setSpecialtyId] = useState<number | null>(null)
  const [format, setFormat] = useState<Format>('ANY')
  const [specialties, setSpecialties] = useState<Specialty[]>([])

  /* Home's "Book a session" / "Book a class" buttons arrive here with a filter
     already applied, so every result is something the client can actually book
     rather than a list they have to narrow themselves. Both are dismissible —
     an invisible filter is worse than no filter. */
  const [bookableOnly, setBookableOnly] = useState(searchParams.get('bookable') === '1')
  const [withClassesOnly, setWithClassesOnly] = useState(searchParams.get('withClasses') === '1')

  // Packages — desired duration, session count, or a single individual
  // session; picking one reveals a price range scoped to that selection,
  // and the closest-matching coaches for it rank first.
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

  // Load specialties + session-count options + gym class types once for the filter sheet
  useEffect(() => {
    leaderboardsApi.get().then(setLeaderboards).catch(() => { /* no boards is a fine Explore */ })
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
    sessionCountOptionsApi.listActive().then(setSessionCountOptions).catch(() => {})
    sessionTypesApi.listActive('GYM').then(setGymClassTypes).catch(() => {})
  }, [])

  useEffect(() => {
    if (tab !== 'gyms' || classNamesByGym.size > 0) return
    schedulesApi.listUpcomingAcrossGyms(200).then(classes => {
      const map = new Map<number, string[]>()
      for (const c of classes) {
        if (c.gymId == null || !c.className) continue
        const names = map.get(c.gymId) ?? []
        if (!names.includes(c.className)) map.set(c.gymId, [...names, c.className])
      }
      setClassNamesByGym(map)
    }).catch(() => { /* cards just show no tags */ })
  }, [tab]) // eslint-disable-line react-hooks/exhaustive-deps

  // Single ranked coach search — every filter (plus the search box) feeds this
  // one call, closest-to-farthest. Waits (skeleton) only while a position is
  // known to be on its way, and refetches when the client has moved (~100 m).
  useEffect(() => {
    if (tab !== 'coaches' || !profileId) return
    if (!location.settled) { setLoadingCoaches(true); return }
    const id = setTimeout(runRecommend, 300) // 300ms debounce
    return () => clearTimeout(id)
  }, [tab, profileId, search, specialtyId, format, minRating,
      availableOnly, packageFilter, packageDays, packageSessionCount, packageMinPrice, packageMaxPrice,
      location.settled, location.pointKey, nearestFirst])

  useEffect(() => {
    if (tab !== 'gyms') return
    if (!location.settled) { setLoading(true); return }
    const id = setTimeout(runGymSearch, 300)
    return () => clearTimeout(id)
  }, [tab, search, gymMinRating, gymClassTypeId, withClassesOnly,
      location.settled, location.pointKey, nearestFirst])

  async function runRecommend() {
    if (!profileId) return
    setLoadingCoaches(true)
    try {
      const results = await coachesApi.recommend({
        clientProfileId: profileId,
        search,
        specialtyId,
        onlineOnly: format === 'ONLINE',
        minRating: minRating === '' ? null : minRating,
        availableOnly,
        packageType: packageFilter === 'ANY' ? null : packageFilter,
        packageValue: packageFilter === 'TIME_BASED' ? packageDays
          : packageFilter === 'SESSION_COUNT' ? packageSessionCount
          : null,
        packageMinPrice: packageFilter !== 'ANY' && packageMinPrice ? Number(packageMinPrice) : null,
        packageMaxPrice: packageFilter !== 'ANY' && packageMaxPrice ? Number(packageMaxPrice) : null,
        near: nearParams(),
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
      const results = await gymsApi.search({ search, classTypeId: gymClassTypeId, near: nearParams() })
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

  /* The server ranks; these only narrow or reorder what it returned.
     In-person: a coach whose gym is suspended can't sell in-person sessions. */
  const shownCoaches = useMemo(() => {
    let rows = format === 'IN_PERSON' ? coaches.filter(c => !c.inPersonPaused) : coaches
    if (category === 'today') rows = rows.filter(c => c.availableToday)
    if (category === 'top') {
      rows = [...rows].sort((a, b) => (b.averageRating ?? -1) - (a.averageRating ?? -1))
    }
    if (category === 'new') {
      rows = [...rows].sort((a, b) => (b.joinedAt ?? '').localeCompare(a.joinedAt ?? ''))
    }
    return rows
  }, [coaches, format, category])

  const shownGyms = useMemo(() => category === 'top'
    ? gyms.filter(g => Number(g.averageRating ?? 0) >= TOP_GYM_RATING)
        .sort((a, b) => Number(b.averageRating ?? 0) - Number(a.averageRating ?? 0))
    : gyms, [gyms, category])

  function resetCoachFilters() {
    setMinRating(''); setAvailableOnly(false); setSpecialtyId(null); setFormat('ANY')
    setPackageFilter('ANY'); setPackageDays(null); setPackageSessionCount(null)
    setPackageMinPrice(''); setPackageMaxPrice(''); setBookableOnly(false)
  }
  function resetGymFilters() {
    setGymMinRating(''); setGymClassTypeId(null); setWithClassesOnly(false)
  }

  const activeFilterCount = tab === 'coaches'
    ? [minRating !== '', availableOnly, specialtyId != null, format !== 'ANY', packageFilter !== 'ANY'].filter(Boolean).length
    : [gymMinRating !== '', gymClassTypeId != null, withClassesOnly].filter(Boolean).length

  const ratingQuick = tab === 'coaches' ? minRating : gymMinRating
  function toggleRatingQuick() {
    const next = ratingQuick === 4.5 ? '' : 4.5
    if (tab === 'coaches') setMinRating(next)
    else setGymMinRating(next)
  }

  function openCategory(key: 'near' | Category) {
    if (key === 'near') {
      // The existing map of this tab's results — coaches on Coaches, gyms on
      // Gyms — around the client. The location prompt is the usual one, asked
      // again if they haven't shared a position yet.
      setCategory(null)
      setView('map')
      setSelectedId(null)
      if (!location.point) location.retry()
      return
    }
    setView('list')
    setCategory(c => (c === key ? null : key))
    setShowAllRecommended(false)
  }

  const loadingList = tab === 'coaches' ? loadingCoaches : loading
  const resultCount = tab === 'coaches' ? shownCoaches.length : shownGyms.length

  return (
    <div className="pb-4">
      {/* Header */}
      <div className="px-5 pt-6 flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h1 className="text-[30px] font-extrabold tracking-tight leading-tight text-ink-900">{t('nav.explore')}</h1>
          {tab === 'coaches' && (
            <p className="text-sm text-ink-500 mt-1 max-w-[17rem] leading-snug">{t('client.explore.subtitle')}</p>
          )}
        </div>
        {/* List or map — two views of the same results. */}
        <button
          onClick={() => { setView(v => (v === 'map' ? 'list' : 'map')); setSelectedId(null) }}
          aria-pressed={view === 'map'}
          className={`shrink-0 h-11 px-3.5 rounded-2xl inline-flex items-center gap-1.5 text-sm font-semibold
                      border transition-colors ${view === 'map'
                        ? 'bg-brand-fill text-on-fill border-transparent'
                        : 'bg-surface text-ink-900 border-ink-100 shadow-card'}`}
        >
          {view === 'map' ? <List className="w-4 h-4" /> : <MapIcon className="w-4 h-4" />}
          {t(view === 'map' ? 'map.view.list' : 'map.view.map')}
        </button>
      </div>

      <div className="px-5 mt-4 space-y-3">
        {/* Coaches | Gyms */}
        <div className="flex gap-1 p-1 rounded-full bg-ink-100" role="tablist">
          {(['coaches', 'gyms'] as Tab[]).map(tabKey => (
            <button
              key={tabKey}
              role="tab"
              aria-selected={tab === tabKey}
              onClick={() => selectTab(tabKey)}
              className={`flex-1 h-9 text-sm font-semibold rounded-full transition-colors ${
                tab === tabKey ? 'bg-brand-fill text-on-fill shadow-card' : 'text-ink-500'}`}
            >
              {t(`client.explore.tab.${tabKey}`)}
            </button>
          ))}
        </div>
        {/* Search — by name, within the tab */}
        <label className="flex items-center gap-2.5 h-12 px-4 rounded-2xl bg-surface border border-ink-100 shadow-card
                          focus-within:border-border-brand">
          <Search className="w-5 h-5 text-ink-500 shrink-0" aria-hidden />
          <input
            type="text"
            value={search}
            onChange={e => setSearch(e.target.value)}
            placeholder={t(tab === 'coaches' ? 'client.explore.searchCoaches' : 'client.explore.searchGyms')}
            aria-label={t(tab === 'coaches' ? 'client.explore.searchCoaches' : 'client.explore.searchGyms')}
            className="flex-1 min-w-0 bg-transparent text-sm text-ink-900 placeholder:text-ink-500 outline-none"
          />
        </label>

      </div>

      {/* Quick filters */}
      <div className="mt-3 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
        <QuickChip
          active={!!location.point && nearestFirst}
          onClick={() => (location.point ? setNearestFirst(v => !v) : location.retry())}
          icon={<MapPin className="w-4 h-4" />}
          label={t(location.point ? 'map.nearYou' : 'map.useMyLocation')}
          trailing={location.point ? <ChevronDown className="w-3.5 h-3.5 opacity-60" /> : undefined}
        />
        <QuickChip
          active={ratingQuick === 4.5}
          onClick={toggleRatingQuick}
          icon={<Star className="w-4 h-4 fill-amber-400 text-amber-400" />}
          label="4.5+"
        />
        <QuickChip
          active={activeFilterCount > 0}
          onClick={() => setShowFilters(true)}
          icon={<SlidersHorizontal className="w-4 h-4" />}
          label={t('client.explore.filters.title')}
          trailing={activeFilterCount > 0 ? (
            <span className="min-w-5 h-5 px-1 rounded-full bg-brand-fill text-on-fill text-[11px] font-bold
                             inline-flex items-center justify-center">{activeFilterCount}</span>
          ) : undefined}
        />
      </div>

      {/* Explore shortcuts */}
      <section className="mt-5">
        <div className="px-5 flex items-baseline justify-between">
          <h2 className="font-bold text-ink-900 text-[19px]">{t('client.explore.categories.title')}</h2>
          {tab === 'coaches' && (
            <button onClick={() => setShowAllCategories(v => !v)} className="text-xs font-semibold text-brand py-2 -my-2">
              {showAllCategories ? t('client.explore.showLess') : t('common.seeAll')}
            </button>
          )}
        </div>
        <div className={showAllCategories || tab === 'gyms'
          ? 'mt-3 px-5 grid grid-cols-2 gap-3'
          : 'mt-3 flex gap-3 overflow-x-auto px-5 scroll-px-5 pb-1 snap-x [scrollbar-width:none] [&::-webkit-scrollbar]:hidden'}>
          {CATEGORIES[tab].map(c => (
            <CategoryCard
              key={c.key}
              image={c.image}
              title={t(`client.explore.categories.${c.key}.title`)}
              subtitle={t(`client.explore.categories.${c.key}.${tab === 'gyms' ? 'gymSubtitle' : 'subtitle'}`)}
              active={c.key !== 'near' && category === c.key}
              wide={showAllCategories || tab === 'gyms'}
              onClick={() => openCategory(c.key)}
            />
          ))}
        </div>
      </section>

      <div className="px-5 mt-6 space-y-4">
        {tab === 'coaches' && leaderboards?.enabled && (
          <Leaderboard kind="coaches" entries={leaderboards.coaches} />
        )}
        {tab === 'gyms' && leaderboards?.enabled && (
          <Leaderboard kind="gyms" entries={leaderboards.gyms} />
        )}

        {tab === 'coaches' && profileId && (
          <div>
            <div className="flex items-baseline justify-between mb-3 gap-3">
              <h2 className="font-bold text-ink-900 text-[19px] truncate">
                {category ? t(`client.explore.categories.${category}.title`) : t('client.explore.recommended')}
              </h2>
              {category ? (
                <button onClick={() => setCategory(null)} className="text-xs font-semibold text-brand py-2 -my-2 shrink-0">
                  {t('client.explore.clearCategory')}
                </button>
              ) : shownCoaches.length > RECOMMENDED_SHOWN && view === 'list' ? (
                <button onClick={() => setShowAllRecommended(v => !v)} className="text-xs font-semibold text-brand py-2 -my-2 shrink-0">
                  {showAllRecommended ? t('client.explore.showLess') : t('common.seeAll')}
                </button>
              ) : null}
            </div>

            {bookableOnly && (
              <FilterChip
                label={t('client.explore.bookableChip')}
                onClear={() => { setBookableOnly(false); setPackageFilter('ANY'); setAvailableOnly(false) }}
              />
            )}

            {/* The map stays up through a refetch (showing the previous results)
                so a new search never throws away the client's pan and zoom. */}
            {loadingCoaches && (view === 'list' || coaches.length === 0) ? (
              <SkeletonList rows={3} />
            ) : shownCoaches.length === 0 ? (
              <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title={t('gym.browseCoaches.empty')}
                description={t('client.explore.tryDifferent')}
                action={{ label: t('coach.clearFilters'), onClick: () => {
                  setSearch(''); setCategory(null); resetCoachFilters()
                } }} />
            ) : view === 'map' ? (
              <ResultsMap
                rows={shownCoaches}
                label={c => c.fullName}
                me={location.position}
                selectedId={selectedId}
                onSelect={setSelectedId}
                preview={c => (
                  <MapPreview
                    title={c.fullName}
                    meta={c.specialtyNames.slice(0, 3).join(' · ') || c.city}
                    distance={c.distanceKm != null ? fmt.distance(c.distanceKm) : null}
                    rating={c.ratingCount > 0 ? c.averageRating : null}
                    action={t('map.viewCoach')}
                    onOpen={() => navigate(`/client/coach/${c.id}`)}
                  />
                )}
              />
            ) : (
              <div className="space-y-4">
                {(showAllRecommended || category ? shownCoaches : shownCoaches.slice(0, RECOMMENDED_SHOWN)).map(c => (
                  <CoachCard key={c.id} c={c} onClick={() => navigate(`/client/coach/${c.id}`)} />
                ))}
              </div>
            )}
          </div>
        )}

        {tab === 'gyms' && (
          <div>
            <div className="flex items-baseline justify-between mb-3 gap-3">
              <h2 className="font-bold text-ink-900 text-[19px] truncate">
                {category ? t(`client.explore.categories.${category}.title`) : t('client.explore.recommended')}
              </h2>
              {category ? (
                <button onClick={() => setCategory(null)} className="text-xs font-semibold text-brand py-2 -my-2 shrink-0">
                  {t('client.explore.clearCategory')}
                </button>
              ) : shownGyms.length > RECOMMENDED_SHOWN && view === 'list' ? (
                <button onClick={() => setShowAllRecommended(v => !v)} className="text-xs font-semibold text-brand py-2 -my-2 shrink-0">
                  {showAllRecommended ? t('client.explore.showLess') : t('common.seeAll')}
                </button>
              ) : null}
            </div>

            {withClassesOnly && (
              <FilterChip
                label={t('client.explore.withClassesChip')}
                onClear={() => setWithClassesOnly(false)}
              />
            )}

            {loading && (view === 'list' || gyms.length === 0) ? (
              <SkeletonList rows={3} />
            ) : shownGyms.length === 0 ? (
              <EmptyState icon={<Building2 className="w-6 h-6 text-brand" />} title={t('client.explore.noGyms')}
                description={t('client.explore.tryDifferent')}
                action={{ label: t('coach.clearFilters'), onClick: () => { setSearch(''); setCategory(null); resetGymFilters() } }} />
            ) : view === 'map' ? (
              <ResultsMap
                rows={shownGyms}
                label={g => g.businessName}
                me={location.position}
                selectedId={selectedId}
                onSelect={setSelectedId}
                preview={g => (
                  <MapPreview
                    title={g.businessName}
                    meta={[g.area, g.city].filter(Boolean).join(' · ')}
                    distance={g.distanceKm != null ? fmt.distance(g.distanceKm) : null}
                    rating={g.averageRating != null ? Number(g.averageRating) : null}
                    action={t('map.viewGym')}
                    onOpen={() => navigate(`/client/gym/${g.id}`)}
                  />
                )}
              />
            ) : (
              <div className="space-y-4">
                {(showAllRecommended || category ? shownGyms : shownGyms.slice(0, RECOMMENDED_SHOWN)).map(g => (
                  <GymCard key={g.id} g={g} classNames={classNamesByGym.get(g.id) ?? []}
                    onClick={() => navigate(`/client/gym/${g.id}`)} />
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {showFilters && (
        <FiltersSheet
          tab={tab}
          count={resultCount}
          loading={loadingList}
          onClose={() => setShowFilters(false)}
          onReset={tab === 'coaches' ? resetCoachFilters : resetGymFilters}
          coach={{
            minRating, setMinRating, availableOnly, setAvailableOnly, specialtyId, setSpecialtyId,
            specialties, format, setFormat, packageFilter, setPackageFilter, packageDays, setPackageDays,
            packageSessionCount, setPackageSessionCount, packageMinPrice, setPackageMinPrice,
            packageMaxPrice, setPackageMaxPrice, sessionCountOptions,
          }}
          gym={{
            minRating: gymMinRating, setMinRating: setGymMinRating, classTypeId: gymClassTypeId,
            setClassTypeId: setGymClassTypeId, classTypes: gymClassTypes, withClassesOnly, setWithClassesOnly,
          }}
        />
      )}
    </div>
  )
}

function QuickChip({ active, onClick, icon, label, trailing }: {
  active: boolean; onClick: () => void; icon: React.ReactNode; label: string; trailing?: React.ReactNode
}) {
  return (
    <button
      onClick={onClick}
      aria-pressed={active}
      className={`shrink-0 h-10 px-3.5 rounded-full inline-flex items-center gap-1.5 text-sm font-semibold border
                  transition-colors ${active
                    ? 'bg-surface-tint-1 border-border-brand text-brand'
                    : 'bg-surface border-ink-100 text-ink-900 shadow-card'}`}
    >
      {icon}
      {label}
      {trailing}
    </button>
  )
}

function CategoryCard({ image, title, subtitle, active, wide, onClick }: {
  image: string; title: string; subtitle: string; active: boolean; wide: boolean; onClick: () => void
}) {
  return (
    <button
      onClick={onClick}
      aria-pressed={active}
      className={`relative overflow-hidden rounded-[18px] text-start snap-start shrink-0 active:scale-[0.98]
                  transition-transform ${wide ? 'h-[120px]' : 'w-[124px] h-[148px]'}
                  ${active ? 'ring-2 ring-offset-2 ring-offset-surface ring-border-brand' : ''}`}
    >
      <img src={image} alt="" className="absolute inset-0 w-full h-full object-cover" />
      <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/20 to-transparent" />
      <div className="absolute inset-x-0 bottom-0 p-3">
        <p className="text-white font-bold text-sm leading-tight">{title}</p>
        <p className="text-white/80 text-[11px] mt-0.5 truncate">{subtitle}</p>
      </div>
    </button>
  )
}

/** The photo-led marketplace card: photo with rating and online status, then
 *  who, what, where, when, and from how much. */
function CoachCard({ c, onClick }: { c: CoachProfileResponse; onClick: () => void }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  return (
    <button
      onClick={onClick}
      className="w-full text-start rounded-[22px] overflow-hidden bg-surface border border-ink-100 shadow-card
                 active:scale-[0.99] transition-transform"
    >
      <VenueImage
        name={c.fullName}
        image={c.photoImage}
        aspect="16/9"
        rounded="rounded-none"
        fallbackIcon={<User className="w-12 h-12" strokeWidth={1.25} />}
      >
        {c.ratingCount > 0 && (
          <span className="absolute top-3 start-3 inline-flex items-center gap-1 rounded-full bg-black/55
                           backdrop-blur-sm px-2.5 py-1">
            <StarIcon size={12} />
            <span className="text-xs font-semibold text-white">{(c.averageRating ?? 0).toFixed(1)}</span>
            <span className="text-xs text-white/85">({c.ratingCount})</span>
          </span>
        )}
        {c.offersOnline && (
          <span className="absolute bottom-3 end-3 inline-flex items-center gap-1.5 rounded-full bg-black/55
                           backdrop-blur-sm px-2.5 py-1 text-xs font-medium text-white">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" aria-hidden />
            {t('deliveryMode.online')}
          </span>
        )}
      </VenueImage>

      <div className="flex gap-3 p-4">
        <Avatar name={c.fullName} image={c.photoImage} />
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2 min-w-0">
            <p className="font-bold text-[17px] text-ink-900 leading-tight truncate">{c.fullName}</p>
            {c.isVerifiedTopCoach && <span className="shrink-0"><VerifiedBadge /></span>}
          </div>
          <p className="text-sm text-ink-500 mt-0.5 truncate">
            {c.specialtyNames[0] ?? t('client.home.personalTraining')}
          </p>
          {(c.distanceKm != null || c.availableToday || c.city) && (
            <p className="text-xs text-ink-500 mt-1.5 flex items-center gap-1 min-w-0">
              <MapPin className="w-3.5 h-3.5 shrink-0" aria-hidden />
              <span className="truncate">
                {c.distanceKm != null ? fmt.distance(c.distanceKm) : c.city}
                {c.availableToday && (
                  <> · <span className="text-emerald-500 font-medium">{t('client.explore.availableToday')}</span></>
                )}
              </span>
            </p>
          )}
          {c.bio && <p className="text-sm text-ink-700 mt-1.5 line-clamp-1">{c.bio}</p>}
          {c.specialtyNames.length > 0 && (
            <div className="flex flex-wrap gap-1.5 mt-2">
              {c.specialtyNames.slice(0, 3).map(s => (
                <span key={s} className="px-2 py-0.5 rounded-md bg-ink-100 text-[11px] font-medium text-ink-700">{s}</span>
              ))}
            </div>
          )}
          <div className="mt-2.5 flex items-center justify-between gap-2">
            {c.startingPriceEgp != null ? (
              <p className="text-sm text-ink-500">
                <Trans i18nKey="client.explore.fromPrice" values={{ price: fmt.egpWhole(c.startingPriceEgp) }}
                  components={{ 1: <span className="font-bold text-ink-900 text-base" /> }} />
              </p>
            ) : <span />}
            <ChevronRight className="w-5 h-5 text-ink-500 rtl-mirror shrink-0" aria-hidden />
          </div>
        </div>
      </div>
    </button>
  )
}

function Avatar({ name, image }: { name: string; image: string | null }) {
  return (
    <span className="w-12 h-12 rounded-full overflow-hidden shrink-0 ring-2 ring-ink-100">
      <VenueImage name={name} image={image} aspect="1/1" rounded="rounded-full"
        fallbackIcon={<User className="w-5 h-5" />} />
    </span>
  )
}

/** Same card language as the coaches': photo with rating, then where it is,
 *  the classes it runs, how far, and from how much a month. */
function GymCard({ g, classNames, onClick }: { g: GymResponse; classNames: string[]; onClick: () => void }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const rating = g.averageRating != null ? Number(g.averageRating) : null
  const place = [g.area, g.city].filter(Boolean).join(' · ')
  return (
    <button
      onClick={onClick}
      className="w-full text-start rounded-[22px] overflow-hidden bg-surface border border-ink-100 shadow-card
                 active:scale-[0.99] transition-transform"
    >
      <VenueImage name={g.businessName} image={g.coverImage} aspect="16/9" rounded="rounded-none"
        fallbackIcon={<Dumbbell className="w-12 h-12" strokeWidth={1.25} />}>
        {rating != null && (
          <span className="absolute top-3 start-3 inline-flex items-center gap-1 rounded-full bg-black/55
                           backdrop-blur-sm px-2.5 py-1">
            <StarIcon size={12} />
            <span className="text-xs font-semibold text-white">{rating.toFixed(1)}</span>
            {g.ratingCount ? <span className="text-xs text-white/85">({g.ratingCount})</span> : null}
          </span>
        )}
      </VenueImage>
      <div className="p-4">
        <p className="font-bold text-[19px] text-ink-900 leading-tight truncate">{g.businessName}</p>
        {place && (
          <p className="text-sm text-ink-500 mt-1.5 flex items-center gap-1.5 min-w-0">
            <MapPin className="w-4 h-4 shrink-0 text-brand" aria-hidden />
            <span className="truncate">{place}</span>
          </p>
        )}
        {classNames.length > 0 && (
          <div className="flex flex-wrap gap-1.5 mt-3">
            {classNames.slice(0, 4).map(n => (
              <span key={n} className="px-2.5 py-1 rounded-full border border-ink-100 bg-ink-100/60
                                       text-xs font-medium text-ink-700">{n}</span>
            ))}
          </div>
        )}
        <div className="mt-3 flex items-center justify-between gap-2">
          {g.distanceKm != null ? (
            <p className="text-sm text-ink-500 flex items-center gap-1.5 min-w-0">
              <Navigation className="w-4 h-4 shrink-0 text-brand fill-current" aria-hidden />
              <span className="truncate">{t('client.home.away', { distance: fmt.distance(g.distanceKm) })}</span>
            </p>
          ) : <span />}
          <span className="flex items-center gap-1 shrink-0">
            {g.startingMonthlyPriceEgp != null && (
              <span className="text-sm text-ink-700">
                <Trans i18nKey="client.explore.fromMonthly" values={{ price: fmt.egpWhole(g.startingMonthlyPriceEgp) }}
                  components={{ 1: <span className="font-bold text-ink-900 text-base" /> }} />
              </span>
            )}
            <ChevronRight className="w-5 h-5 text-ink-500 rtl-mirror" aria-hidden />
          </span>
        </div>
      </div>
    </button>
  )
}

/* ─────────────────────────── Filters sheet ─────────────────────────── */

type CoachFilterState = {
  minRating: number | ''; setMinRating: (v: number | '') => void
  availableOnly: boolean; setAvailableOnly: (v: boolean) => void
  specialtyId: number | null; setSpecialtyId: (v: number | null) => void
  specialties: Specialty[]
  format: Format; setFormat: (v: Format) => void
  packageFilter: PackageFilter; setPackageFilter: (v: PackageFilter) => void
  packageDays: number | null; setPackageDays: (v: number | null) => void
  packageSessionCount: number | null; setPackageSessionCount: (v: number | null) => void
  packageMinPrice: string; setPackageMinPrice: (v: string) => void
  packageMaxPrice: string; setPackageMaxPrice: (v: string) => void
  sessionCountOptions: SessionCountOption[]
}
type GymFilterState = {
  minRating: number | ''; setMinRating: (v: number | '') => void
  classTypeId: number | null; setClassTypeId: (v: number | null) => void
  classTypes: SessionTypeResponse[]
  withClassesOnly: boolean; setWithClassesOnly: (v: boolean) => void
}

/**
 * Every filter for the current tab, in a bottom sheet. Choices apply as they
 * are made (the list behind refetches), so the button's count is the real
 * number of results, not a guess. No location section: the map and the
 * "Near you" chip cover where.
 */
function FiltersSheet({ tab, count, loading, onClose, onReset, coach, gym }: {
  tab: Tab; count: number; loading: boolean; onClose: () => void; onReset: () => void
  coach: CoachFilterState; gym: GymFilterState
}) {
  const { t } = useTranslation()
  const title = t('client.explore.filters.title')
  return (
    <Dialog
      label={title}
      onClose={onClose}
      className="fixed inset-0 z-[60] bg-black/55 flex items-end justify-center"
      onClick={e => { if (e.target === e.currentTarget) onClose() }}
    >
      <div className="w-full max-w-[430px] max-h-[92dvh] flex flex-col rounded-t-[28px] bg-surface shadow-card-md">
        <div className="pt-2.5 flex justify-center" aria-hidden>
          <span className="w-10 h-1 rounded-full bg-ink-300" />
        </div>
        <div className="flex items-center justify-between px-5 pt-2 pb-3">
          <h2 className="text-[26px] font-extrabold tracking-tight text-ink-900">{title}</h2>
          <div className="flex items-center gap-1">
            <button onClick={onReset} className="h-10 px-3 text-sm font-medium text-ink-700">
              {t('client.explore.filters.reset')}
            </button>
            <button onClick={onClose} aria-label={t('common.close')}
              className="w-10 h-10 rounded-full flex items-center justify-center text-ink-900">
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto px-5 pb-4">
          {tab === 'coaches' ? <CoachFilters f={coach} /> : <GymFilters f={gym} />}
        </div>

        <div className="px-5 pt-3 border-t border-ink-100"
          style={{ paddingBottom: 'max(16px, env(safe-area-inset-bottom))' }}>
          <Button fullWidth onClick={onClose} loading={loading}>
            {t('client.explore.filters.show', { count })}
          </Button>
        </div>
      </div>
    </Dialog>
  )
}

function FilterSection({ icon, title, children }: { icon: React.ReactNode; title: string; children: React.ReactNode }) {
  return (
    <section className="py-4 border-b border-ink-100 last:border-0">
      <h3 className="flex items-center gap-2 font-bold text-ink-900 mb-3">
        <span className="text-ink-700">{icon}</span>{title}
      </h3>
      {children}
    </section>
  )
}

function Pill({ selected, onClick, children }: { selected: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      onClick={onClick}
      aria-pressed={selected}
      className={`h-10 px-4 rounded-full text-sm font-medium border transition-colors ${selected
        ? 'bg-brand-fill text-on-fill border-transparent'
        : 'border-ink-300 text-ink-700'}`}
    >
      {children}
    </button>
  )
}

function Switch({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <button
      role="switch"
      aria-checked={checked}
      onClick={() => onChange(!checked)}
      className="w-full flex items-center justify-between gap-3 rounded-2xl border border-ink-100 px-4 h-14"
    >
      <span className="text-sm text-ink-900">{label}</span>
      <span className={`relative w-12 h-7 rounded-full transition-colors ${checked ? 'bg-brand-fill' : 'bg-ink-300'}`}>
        <span className={`absolute top-0.5 w-6 h-6 rounded-full bg-white shadow transition-[inset-inline-start]
                          ${checked ? 'start-[22px]' : 'start-0.5'}`} />
      </span>
    </button>
  )
}

function RatingPills({ value, onChange }: { value: number | ''; onChange: (v: number | '') => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap gap-2">
      {[0, 3, 4, 4.5].map(r => (
        <Pill key={r} selected={(value === '' ? 0 : value) === r} onClick={() => onChange(r === 0 ? '' : r)}>
          {r === 0 ? t('filters.anyRating') : `${r}+ ★`}
        </Pill>
      ))}
    </div>
  )
}

function CoachFilters({ f }: { f: CoachFilterState }) {
  const { t } = useTranslation()
  const [query, setQuery] = useState('')
  const [allSpecialties, setAllSpecialties] = useState(false)

  // The lead names first (in that order), then everything else.
  const ordered = useMemo(() => {
    const lead = LEAD_SPECIALTIES
      .map(n => f.specialties.find(s => s.name.toLowerCase() === n || s.name.toLowerCase().startsWith(n)))
      .filter((s): s is Specialty => !!s)
    return [...new Set([...lead, ...f.specialties])]
  }, [f.specialties])
  const q = query.trim().toLowerCase()
  const matching = q ? ordered.filter(s => s.name.toLowerCase().includes(q)) : ordered
  // The picked one stays visible even when it falls outside the first few.
  const visible = allSpecialties || q ? matching : matching.slice(0, SPECIALTIES_SHOWN)
  const picked = f.specialties.find(s => s.id === f.specialtyId)
  const shown = picked && !visible.includes(picked) ? [picked, ...visible] : visible

  return (
    <>
      <FilterSection icon={<Star className="w-5 h-5" />} title={t('gym.browseCoaches.minRating')}>
        <RatingPills value={f.minRating} onChange={f.setMinRating} />
      </FilterSection>

      <FilterSection icon={<CalendarCheck className="w-5 h-5" />} title={t('client.explore.filters.availability')}>
        <Switch checked={f.availableOnly} onChange={f.setAvailableOnly} label={t('gym.browseCoaches.openSlotsOnly')} />
      </FilterSection>

      <FilterSection icon={<Dumbbell className="w-5 h-5" />} title={t('client.explore.filters.specialty')}>
        <label className="flex items-center gap-2 h-11 px-3.5 rounded-xl bg-ink-100 mb-3">
          <Search className="w-4 h-4 text-ink-500" aria-hidden />
          <input value={query} onChange={e => setQuery(e.target.value)}
            placeholder={t('client.explore.filters.searchSpecialties')}
            aria-label={t('client.explore.filters.searchSpecialties')}
            className="flex-1 min-w-0 bg-transparent text-sm text-ink-900 placeholder:text-ink-500 outline-none" />
        </label>
        <div className="flex flex-wrap gap-2">
          {shown.map(s => (
            <Pill key={s.id} selected={f.specialtyId === s.id}
              onClick={() => f.setSpecialtyId(f.specialtyId === s.id ? null : s.id)}>
              {s.name}
            </Pill>
          ))}
          {shown.length === 0 && <p className="text-sm text-ink-500">{t('client.explore.filters.noSpecialty')}</p>}
        </div>
        {!q && ordered.length > SPECIALTIES_SHOWN && (
          <button onClick={() => setAllSpecialties(v => !v)}
            className="mt-3 text-sm font-semibold text-brand inline-flex items-center gap-1">
            {allSpecialties ? t('client.explore.showLess') : t('client.explore.filters.allSpecialties')}
            {!allSpecialties && <ChevronRight className="w-4 h-4 rtl-mirror" />}
          </button>
        )}
      </FilterSection>

      <FilterSection icon={<Layers className="w-5 h-5" />} title={t('client.explore.filters.format')}>
        <div className="flex flex-wrap gap-2">
          {(['ANY', 'ONLINE', 'IN_PERSON'] as Format[]).map(v => (
            <Pill key={v} selected={f.format === v} onClick={() => f.setFormat(v)}>
              {v === 'ANY' ? t('filters.anyRating') : t(v === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
            </Pill>
          ))}
        </div>
      </FilterSection>

      <FilterSection icon={<Package className="w-5 h-5" />} title={t('coach.availability.packages')}>
        <div className="flex flex-wrap gap-2">
          {(['ANY', 'TIME_BASED', 'SESSION_COUNT', 'INDIVIDUAL_SESSION'] as PackageFilter[]).map(v => (
            <Pill key={v} selected={f.packageFilter === v} onClick={() => f.setPackageFilter(v)}>
              {t(`client.explore.packageFilter.${v}`)}
            </Pill>
          ))}
        </div>

        {f.packageFilter === 'TIME_BASED' && (
          <div className="flex flex-wrap gap-2 mt-3">
            {DURATION_OPTIONS.map(d => (
              <Pill key={d.days} selected={f.packageDays === d.days} onClick={() => f.setPackageDays(d.days)}>
                {t('client.explore.months', { count: d.months })}
              </Pill>
            ))}
          </div>
        )}

        {f.packageFilter === 'SESSION_COUNT' && (
          <div className="flex flex-wrap gap-2 mt-3">
            {f.sessionCountOptions.map(o => (
              <Pill key={o.id} selected={f.packageSessionCount === o.sessionCount}
                onClick={() => f.setPackageSessionCount(o.sessionCount)}>
                {o.sessionCount}
              </Pill>
            ))}
          </div>
        )}

        {/* Price range appears once a package option is picked, scoped to
            that selection: this package's price, or the individual-session price. */}
        {f.packageFilter !== 'ANY' && (
          <div className="flex gap-2 mt-3">
            <input type="number" min={0} placeholder={t('client.explore.minPrice')} value={f.packageMinPrice}
              onChange={e => f.setPackageMinPrice(e.target.value)}
              className="flex-1 min-w-0 h-11 px-3 rounded-xl border border-ink-300 bg-transparent text-sm text-ink-900 outline-none focus:border-border-brand" />
            <input type="number" min={0} placeholder={t('client.explore.maxPrice')} value={f.packageMaxPrice}
              onChange={e => f.setPackageMaxPrice(e.target.value)}
              className="flex-1 min-w-0 h-11 px-3 rounded-xl border border-ink-300 bg-transparent text-sm text-ink-900 outline-none focus:border-border-brand" />
          </div>
        )}
      </FilterSection>
    </>
  )
}

function GymFilters({ f }: { f: GymFilterState }) {
  const { t } = useTranslation()
  return (
    <>
      <FilterSection icon={<Star className="w-5 h-5" />} title={t('gym.browseCoaches.minRating')}>
        <RatingPills value={f.minRating} onChange={f.setMinRating} />
      </FilterSection>

      <FilterSection icon={<CalendarCheck className="w-5 h-5" />} title={t('client.explore.filters.availability')}>
        <Switch checked={f.withClassesOnly} onChange={f.setWithClassesOnly} label={t('client.explore.withClassesChip')} />
      </FilterSection>

      <FilterSection icon={<Dumbbell className="w-5 h-5" />} title={t('client.explore.classType')}>
        <div className="flex flex-wrap gap-2">
          <Pill selected={f.classTypeId == null} onClick={() => f.setClassTypeId(null)}>{t('filters.anyRating')}</Pill>
          {f.classTypes.map(ct => (
            <Pill key={ct.id} selected={f.classTypeId === ct.id} onClick={() => f.setClassTypeId(ct.id)}>{ct.name}</Pill>
          ))}
        </div>
      </FilterSection>
    </>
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

/**
 * The map view of a result list: pins for exactly these rows (a row with no
 * location is counted, not pinned), the client's own dot, and a preview of the
 * selected pin that opens the provider's existing profile.
 */
function ResultsMap<T extends { id: number; latitude?: number | null; longitude?: number | null }>({
  rows, label, me, selectedId, onSelect, preview,
}: {
  rows: T[]
  label: (row: T) => string
  me: { latitude: number; longitude: number; accuracy: number | null } | null
  selectedId: number | null
  onSelect: (id: number | null) => void
  preview: (row: T) => React.ReactNode
}) {
  const { t } = useTranslation()
  const { markers, unlocated } = useMemo(() => toMarkers(rows, label), [rows]) // eslint-disable-line react-hooks/exhaustive-deps
  // A pin whose row a filter just removed has nothing to preview.
  const selected = rows.find(r => r.id === selectedId) ?? null
  return (
    <div className="space-y-3">
      <ProviderMap markers={markers} me={me} selectedId={selected?.id ?? null} onSelect={onSelect} />
      {selected ? preview(selected) : (
        <p className="text-xs text-ink-500">{t('map.tapAPin')}</p>
      )}
      {unlocated > 0 && (
        <p className="text-xs text-ink-500">{t('map.notOnMap', { count: unlocated })}</p>
      )}
    </div>
  )
}

function MapPreview({ title, meta, distance, rating, action, onOpen }: {
  title: string
  meta?: string | null
  distance: string | null
  rating: number | null
  action: string
  onOpen: () => void
}) {
  return (
    <Card className="flex items-center gap-3">
      <div className="flex-1 min-w-0">
        <p className="font-semibold text-ink-900 truncate">{title}</p>
        {meta && <p className="text-xs text-ink-500 mt-0.5 truncate">{meta}</p>}
        <p className="text-xs text-ink-500 mt-0.5 inline-flex items-center gap-1.5">
          {distance && <span className="font-semibold text-brand">{distance}</span>}
          {rating != null && <span className="inline-flex items-center gap-0.5"><StarIcon size={11} /> {rating.toFixed(1)}</span>}
        </p>
      </div>
      <Button onClick={onOpen}>{action}</Button>
    </Card>
  )
}
