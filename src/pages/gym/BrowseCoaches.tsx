import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ChevronDown, ChevronRight, Search, SlidersHorizontal, Star, UserSearch } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { Initials, Sheet, Switch } from '../../components/CoachUI'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import { useAuth } from '../../context/AuthContext'
import type { CoachProfileResponse, Specialty } from '../../types'

/** US-03c's other half - "browse coach profiles" - which previously had
 *  no gym-side entry point at all. Gyms could only react to applications
 *  that came to them, never proactively look for a coach to invite/post
 *  a position toward. Reuses the same search the client side already has,
 *  with the same Refine criteria that are meaningful outside a purchase
 *  context (rating, availability, city, specialty, online-only) - package/
 *  price filters are client-purchase-specific and don't apply to hiring. */
export function GymBrowseCoaches() {
  const { t } = useTranslation()
  const { profileId: gymId } = useAuth()
  const [searchTerm, setSearchTerm] = useState('')
  const [showRefine, setShowRefine] = useState(false)
  const [city, setCity] = useState('')
  const [minRating, setMinRating] = useState<number | ''>('')
  const [availableOnly, setAvailableOnly] = useState(false)
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  const [onlineOnly, setOnlineOnly] = useState(false)
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  // Live search — re-runs as you type, 300ms debounce
  useEffect(() => {
    const id = setTimeout(runSearch, 300)
    return () => clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchTerm, city, minRating, availableOnly, specialtyId, onlineOnly, gymId])

  async function runSearch() {
    setLoading(true)
    try {
      const result = await coachesApi.search({
        search: searchTerm || undefined,
        city: city || undefined,
        specialtyId: specialtyId ? Number(specialtyId) : undefined,
        onlineOnly,
        minRating: minRating === '' ? undefined : minRating,
        availableOnly,
      })
      // This page is for finding coaches to hire, so anyone already on this
      // gym's roster is noise — they're under My Coaches instead.
      setCoaches(result.filter(c => c.affiliatedGymId !== gymId))
    } finally {
      setLoading(false)
    }
  }

  // Name search sits in the bar; the Filters button counts everything else.
  const filterCount = (city.trim() ? 1 : 0) + (minRating !== '' ? 1 : 0) + (specialtyId !== '' ? 1 : 0)
    + (availableOnly ? 1 : 0) + (onlineOnly ? 1 : 0)
  function resetFilters() {
    setCity(''); setMinRating(''); setSpecialtyId(''); setAvailableOnly(false); setOnlineOnly(false)
  }

  return (
    <div>
      <TopHeader title={t('gym.browseCoaches.title')} subtitle={t('gym.browseCoaches.subtitle')} />
      <div className="px-5 pb-6">
        <div className="flex items-center gap-2">
          <label className="flex-1 min-w-0 flex items-center gap-2.5 h-12 px-4 rounded-2xl border border-ink-200 bg-surface
                            focus-within:border-border-brand">
            <Search className="w-[18px] h-[18px] text-ink-500 shrink-0" aria-hidden />
            <input
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder={t('gym.browseCoaches.namePlaceholder')}
              aria-label={t('gym.browseCoaches.namePlaceholder')}
              className="flex-1 min-w-0 bg-transparent text-base text-ink-900 placeholder:text-ink-500 outline-none"
            />
          </label>
          <button type="button" onClick={() => setShowRefine(true)}
            aria-label={t('client.explore.refine')}
            className={`relative w-12 h-12 rounded-2xl border flex items-center justify-center shrink-0 ${
              filterCount > 0 ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-700'}`}>
            <SlidersHorizontal className="w-5 h-5" aria-hidden />
            {filterCount > 0 && (
              <span className="absolute -top-1.5 -end-1.5 min-w-5 h-5 px-1 rounded-full bg-brand-fill text-on-fill text-[11px] font-bold flex items-center justify-center">
                {filterCount}
              </span>
            )}
          </button>
        </div>

        {loading ? (
          <div className="pt-4"><SkeletonList rows={3} /></div>
        ) : coaches.length === 0 ? (
          <EmptyState icon={<UserSearch className="w-6 h-6 text-brand" />} title={t('gym.browseCoaches.empty')} description={t('gym.browseCoaches.emptyHint')}
            action={filterCount > 0 ? { label: t('coach.clearFilters'), onClick: resetFilters } : undefined} />
        ) : (
          <ul className="mt-2">
            {coaches.map((c) => (
              <li key={c.id} className="border-b border-ink-100 last:border-0">
                <Link to={`/gym/coaches/${c.id}`} className="flex items-center gap-3 py-3.5 active:opacity-70">
                  {c.photoImage
                    ? <img src={c.photoImage} alt="" className="w-11 h-11 rounded-[14px] object-cover shrink-0" />
                    : <Initials name={c.fullName} />}
                  <span className="flex-1 min-w-0">
                    <span className="block font-semibold text-ink-900 truncate">{c.fullName}</span>
                    <span className="block text-xs text-ink-500 truncate mt-0.5">
                      {c.specialtyNames.join(t('common.listSeparator')) || t('gym.browseCoaches.generalFitness')}
                    </span>
                    <span className="flex flex-wrap items-center gap-x-2 text-xs text-ink-500 mt-0.5">
                      {c.ratingCount > 0 && (
                        <span className="inline-flex items-center gap-0.5 font-semibold text-ink-700">
                          <Star className="w-3 h-3 text-brand fill-current" aria-hidden />
                          {(c.averageRating ?? 0).toFixed(1)}
                          <span className="font-normal text-ink-500">({c.ratingCount})</span>
                        </span>
                      )}
                      {c.city && <span>{c.city}</span>}
                      {c.offersOnline && <span className="text-brand font-semibold">{t('client.coachDetail.onlineAvailable')}</span>}
                    </span>
                  </span>
                  <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror shrink-0" aria-hidden />
                </Link>
              </li>
            ))}
          </ul>
        )}
      </div>

      {/* Filters apply as they change (the search is live); the sheet's button
          only closes it. */}
      {showRefine && (
        <Sheet label={t('client.explore.refine')} onClose={() => setShowRefine(false)}>
          <h2 className="text-lg font-bold text-ink-900 mb-1">{t('client.explore.refine')}</h2>
          <label className="block py-3 border-b border-ink-100">
            <span className="block text-[15px] font-semibold text-ink-900">{t('auth.field.city')}</span>
            <input type="text" value={city} onChange={e => setCity(e.target.value)}
              placeholder={t('coach.jobBoard.anyCity')}
              className="w-full bg-transparent text-base text-ink-700 placeholder:text-ink-500 outline-none mt-0.5" />
          </label>
          <div className="relative py-3 border-b border-ink-100 flex items-center gap-3">
            <span className="flex-1 min-w-0">
              <span className="block text-[15px] font-semibold text-ink-900">{t('gym.browseCoaches.specialty')}</span>
              <span className="block text-sm text-ink-500 truncate">
                {specialtyId === '' ? t('gym.browseCoaches.anySpecialty') : specialties.find(x => x.id === specialtyId)?.name}
              </span>
            </span>
            <ChevronDown className="w-4 h-4 text-ink-500" aria-hidden />
            <select value={specialtyId} aria-label={t('gym.browseCoaches.specialty')}
              onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}
              className="absolute inset-0 w-full h-full opacity-0 cursor-pointer">
              <option value="">{t('gym.browseCoaches.anySpecialty')}</option>
              {specialties.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>
          </div>
          <div className="py-3 border-b border-ink-100">
            <p className="text-[15px] font-semibold text-ink-900 mb-2">{t('gym.browseCoaches.minRating')}</p>
            <div className="flex gap-2" role="radiogroup" aria-label={t('gym.browseCoaches.minRating')}>
              {[0, 3, 4, 4.5].map(r => {
                const on = (minRating === '' ? 0 : minRating) === r
                return (
                  <button key={r} type="button" role="radio" aria-checked={on} onClick={() => setMinRating(r === 0 ? '' : r)}
                    className={`flex-1 h-10 rounded-xl text-sm font-semibold border ${
                      on ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-700'}`}>
                    {r === 0 ? t('coach.browseClients.any') : `${r}+ ★`}
                  </button>
                )
              })}
            </div>
          </div>
          <div className="py-3 border-b border-ink-100 flex items-center justify-between gap-3">
            <span className="text-[15px] font-semibold text-ink-900">{t('gym.browseCoaches.openSlotsOnly')}</span>
            <Switch checked={availableOnly} onChange={setAvailableOnly} label={t('gym.browseCoaches.openSlotsOnly')} />
          </div>
          <div className="py-3 flex items-center justify-between gap-3">
            <span className="text-[15px] font-semibold text-ink-900">{t('gym.browseCoaches.offersOnline')}</span>
            <Switch checked={onlineOnly} onChange={setOnlineOnly} label={t('gym.browseCoaches.offersOnline')} />
          </div>
          <Button fullWidth className="mt-4" onClick={() => setShowRefine(false)}>
            {t('gym.browseCoaches.showResults')}
          </Button>
          <button type="button" disabled={filterCount === 0} onClick={resetFilters}
            className="w-full h-11 mt-1 text-sm font-semibold text-brand disabled:text-ink-400">
            {t('coach.jobBoard.reset')}
          </button>
        </Sheet>
      )}
    </div>
  )
}
