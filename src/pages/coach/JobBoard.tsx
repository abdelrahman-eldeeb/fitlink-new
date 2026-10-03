import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ArrowRight, ChevronDown, Dumbbell, MapPin, Search, SlidersHorizontal, Star } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { Sheet } from '../../components/CoachUI'
import { StatusBadge } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { CoachApplicationResponse, GymPositionResponse, Specialty } from '../../types'

/** `embedded` drops the page header when this renders inside Hiring, which
 *  supplies its own. Standalone use is unchanged. */
export function CoachJobBoard({ embedded = false }: { embedded?: boolean } = {}) {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [positions, setPositions] = useState<GymPositionResponse[]>([])
  const [applications, setApplications] = useState<CoachApplicationResponse[]>([])
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  // US-03b: "search for gyms with open positions" - this used to be a
  // flat, unfiltered list. Now real filters, matching the same pattern
  // as client coach search.
  const [city, setCity] = useState('')
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  const [showFilters, setShowFilters] = useState(false)
  const [minGymRating, setMinGymRating] = useState<number | ''>('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const hasFilters = city.trim() !== '' || specialtyId !== '' || minGymRating !== ''
  // Specialty sits in the search bar itself; the Filters button counts the rest.
  const refineCount = (city.trim() !== '' ? 1 : 0) + (minGymRating !== '' ? 1 : 0)
  const [applyingId, setApplyingId] = useState<number | null>(null)

  function loadApplications() {
    if (profileId) gymsApi.listApplicationsForCoach(profileId).then(setApplications)
  }

  async function runSearch() {
    setLoading(true)
    try {
      const result = await gymsApi.searchOpenPositions({
        city: city || undefined,
        specialtyId: specialtyId ? Number(specialtyId) : undefined,
        minGymRating: minGymRating ? Number(minGymRating) : undefined,
      })
      setPositions(result)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    runSearch()
    loadApplications()
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [profileId])

  async function handleApply(positionId: number) {
    if (!profileId) return
    setApplyingId(positionId)
    setError(null)
    try {
      await gymsApi.applyToPosition(positionId, profileId)
      loadApplications()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.jobBoard.applyFailed'))
    } finally {
      setApplyingId(null)
    }
  }

  function applicationFor(positionId: number) {
    return applications.find((a) => a.gymPositionId === positionId)
  }

  const selectCls = 'absolute inset-0 w-full h-full opacity-0 cursor-pointer'

  return (
    <div>
      {!embedded && <TopHeader title={t('coach.jobBoard.title')} subtitle={t('coach.jobBoard.subtitle')} showBack={false} />}
      <div className="px-5">
        {/* Specialty is the primary search — it's a bounded list, so a picker
            beats free text. A native <select> sits invisibly over the bar so the
            phone's own picker opens. City and rating narrow it from Filters. */}
        <div className="relative flex items-center gap-2.5 h-12 px-4 rounded-2xl border border-ink-200 bg-surface
                        focus-within:border-border-brand">
          <Search className="w-[18px] h-[18px] text-ink-500 shrink-0" aria-hidden />
          <span className={`flex-1 min-w-0 truncate text-sm ${specialtyId === '' ? 'text-ink-500' : 'text-ink-900 font-semibold'}`}>
            {specialtyId === ''
              ? t('coach.jobBoard.anySpecialty')
              : specialties.find(s => s.id === specialtyId)?.name}
          </span>
          <ChevronDown className="w-4 h-4 text-ink-500 shrink-0" aria-hidden />
          <select
            value={specialtyId}
            onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}
            aria-label={t('coach.jobBoard.anySpecialty')}
            className={selectCls}
          >
            <option value="">{t('coach.jobBoard.anySpecialty')}</option>
            {specialties.map((s) => (
              <option key={s.id} value={s.id}>{s.name}</option>
            ))}
          </select>
        </div>

        <div className="flex items-center gap-2 mt-3 mb-2">
          <button type="button" onClick={() => setShowFilters(true)}
            className={`h-10 px-3.5 rounded-full border text-sm font-semibold inline-flex items-center gap-1.5 shrink-0 ${
              refineCount > 0 ? 'border-border-brand text-brand bg-surface-tint-1' : 'border-ink-200 text-ink-900'}`}>
            <SlidersHorizontal className="w-4 h-4 text-brand" aria-hidden />
            {t('client.explore.refine')}
            {refineCount > 0 && (
              <span className="min-w-5 h-5 px-1.5 rounded-full bg-brand-fill text-on-fill text-[11px] font-bold inline-flex items-center justify-center">
                {refineCount}
              </span>
            )}
          </button>
          <button type="button" onClick={() => setShowFilters(true)}
            className="h-10 px-3.5 rounded-full bg-ink-100 text-sm text-ink-700 inline-flex items-center gap-1.5 min-w-0 flex-1">
            <MapPin className="w-4 h-4 text-brand shrink-0" aria-hidden />
            <span className="truncate">{city.trim() || t('coach.jobBoard.anyCity')}</span>
          </button>
          <button type="button" onClick={runSearch} aria-label={t('common.search')}
            className="w-10 h-10 rounded-full bg-brand-fill text-on-fill flex items-center justify-center shrink-0 active:scale-95 transition-transform">
            <ArrowRight className="w-[18px] h-[18px] rtl-mirror" aria-hidden />
          </button>
        </div>

        {error && <ErrorBanner message={error} />}

        {loading ? (
          <div className="pt-2"><SkeletonList rows={3} /></div>
        ) : positions.length === 0 ? (
          <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title={t('coach.jobBoard.empty')}
            description={hasFilters
              ? t('coach.jobBoard.emptyFiltered')
              : t('coach.jobBoard.emptyNone')}
            /* Offering to clear filters nobody set reads as a bug — the list is
               empty because nothing is open, not because it was narrowed. */
            action={hasFilters
              ? { label: t('coach.clearFilters'), onClick: () => { setCity(''); setSpecialtyId(''); setMinGymRating('') } }
              : undefined} />
        ) : (
          <ul className="mt-1">
            {positions.map((p) => {
              const myApp = applicationFor(p.id)
              return (
                <li key={p.id} className="py-4 border-b border-ink-100 last:border-0">
                  <div className="flex justify-between items-start gap-3">
                    <div className="min-w-0">
                      <p className="font-semibold text-ink-900 leading-snug">{p.title}</p>
                      <Link to={`/coach/gyms/${p.gymId}`} className="text-sm text-brand font-semibold">
                        {p.gymName}
                      </Link>
                      <p className="text-xs text-ink-500 mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5">
                        {p.gymCity && <span>{p.gymCity}</span>}
                        {p.gymAverageRating != null && (
                          <span className="inline-flex items-center gap-0.5">
                            <Star className="w-3 h-3 text-brand fill-current" aria-hidden />
                            {p.gymAverageRating.toFixed(1)}
                          </span>
                        )}
                        {p.specialtyName && <span>{p.specialtyName}</span>}
                      </p>
                    </div>
                    <span className="text-xs text-ink-500 tabular-nums shrink-0">
                      {t('coach.jobBoard.filled', { filled: p.acceptedCount, required: p.requiredCount })}
                    </span>
                  </div>
                  {myApp ? (
                    <div className="mt-2"><StatusBadge status={myApp.status} /></div>
                  ) : (
                    <Button
                      className="mt-3 h-10 px-6"
                      disabled={applyingId === p.id}
                      onClick={() => handleApply(p.id)}
                    >
                      {applyingId === p.id ? t('coach.jobBoard.applying') : t('coach.jobBoard.apply')}
                    </Button>
                  )}
                </li>
              )
            })}
          </ul>
        )}
      </div>

      {showFilters && (
        <Sheet label={t('client.explore.refine')} onClose={() => setShowFilters(false)}>
          <h2 className="text-lg font-bold text-ink-900 mb-1">{t('client.explore.refine')}</h2>
          <div>
            <FilterRow label={t('coach.jobBoard.specialty')}
              value={specialtyId === '' ? t('coach.jobBoard.anySpecialtyShort') : specialties.find(s => s.id === specialtyId)?.name ?? ''}>
              <select value={specialtyId} aria-label={t('coach.jobBoard.specialty')} className={selectCls}
                onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}>
                <option value="">{t('coach.jobBoard.anySpecialtyShort')}</option>
                {specialties.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </FilterRow>
            <label className="flex items-center gap-3 py-3.5 border-b border-ink-100">
              <MapPin className="w-5 h-5 text-brand shrink-0" aria-hidden />
              <span className="flex-1 min-w-0">
                <span className="block text-[15px] font-semibold text-ink-900">{t('auth.field.city')}</span>
                <input
                  value={city}
                  onChange={(e) => setCity(e.target.value)}
                  placeholder={t('coach.jobBoard.anyCity')}
                  aria-label={t('auth.field.city')}
                  className="w-full bg-transparent text-base text-ink-700 placeholder:text-ink-500 outline-none mt-0.5"
                />
              </span>
            </label>
            <FilterRow label={t('coach.jobBoard.minRating')}
              value={minGymRating === '' ? t('coach.jobBoard.anyRating') : t('coach.jobBoard.ratingAtLeast', { rating: minGymRating })}
              icon={<Star className="w-5 h-5 text-brand" aria-hidden />}>
              <select value={minGymRating} aria-label={t('coach.jobBoard.minRating')} className={selectCls}
                onChange={(e) => setMinGymRating(e.target.value ? Number(e.target.value) : '')}>
                <option value="">{t('coach.jobBoard.anyRating')}</option>
                {[3, 3.5, 4, 4.5].map(r => (
                  <option key={r} value={r}>{t('coach.jobBoard.ratingAtLeast', { rating: r })}</option>
                ))}
              </select>
            </FilterRow>
          </div>
          <Button fullWidth className="mt-5" onClick={() => { setShowFilters(false); runSearch() }}>
            {t('coach.jobBoard.applyFilters')}
          </Button>
          <button type="button" disabled={!hasFilters}
            onClick={() => { setCity(''); setSpecialtyId(''); setMinGymRating('') }}
            className="w-full h-11 mt-1 text-sm font-semibold text-brand disabled:text-ink-400">
            {t('coach.jobBoard.reset')}
          </button>
        </Sheet>
      )}
    </div>
  )
}

/** One picker line in the filters sheet: label over the current value, with
 *  the real <select> laid invisibly over the row so the phone's picker opens. */
function FilterRow({ label, value, icon, children }: {
  label: string
  value: string
  icon?: React.ReactNode
  children: React.ReactNode
}) {
  return (
    <div className="relative flex items-center gap-3 py-3.5 border-b border-ink-100">
      <span className="w-5 h-5 shrink-0">{icon ?? <SlidersHorizontal className="w-5 h-5 text-brand" aria-hidden />}</span>
      <span className="flex-1 min-w-0">
        <span className="block text-[15px] font-semibold text-ink-900">{label}</span>
        <span className="block text-sm text-ink-500 truncate">{value}</span>
      </span>
      <ChevronDown className="w-4 h-4 text-ink-500 shrink-0" aria-hidden />
      {children}
    </div>
  )
}
