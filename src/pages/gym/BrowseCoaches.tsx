import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { UserSearch, SlidersHorizontal } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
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

  return (
    <div>
      <TopHeader title={t('gym.browseCoaches.title')} subtitle={t('gym.browseCoaches.subtitle')} />
      <div className="px-5">
        <input
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
          placeholder={t('gym.browseCoaches.namePlaceholder')}
          aria-label={t('gym.browseCoaches.namePlaceholder')}
          className="w-full h-11 px-4 mb-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand"
        />

        <button onClick={() => setShowRefine(v => !v)}
          className="-mt-2 mb-1 py-2 text-xs text-brand font-semibold inline-flex items-center gap-1">
          <SlidersHorizontal className="w-3.5 h-3.5" /> {t('client.explore.refine')}
        </button>

        {showRefine && (
          <Card className="mb-4 space-y-4">
            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">{t('auth.field.city')}</p>
              <input type="text" value={city} onChange={e => setCity(e.target.value)}
                placeholder={t('governorate.Alexandria')}
                aria-label={t('auth.field.city')}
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
                    {r === 0 ? t('coach.browseClients.any') : `${r}+ ★`}
                  </button>
                ))}
              </div>
            </div>

            <label className="flex items-center gap-2 text-sm text-ink-700">
              <input type="checkbox" checked={availableOnly}
                onChange={e => setAvailableOnly(e.target.checked)} className="accent-brand-fill" />
              {t('gym.browseCoaches.openSlotsOnly')}
            </label>

            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">{t('gym.browseCoaches.specialty')}</p>
              <select
                value={specialtyId}
                onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}
                aria-label={t('gym.browseCoaches.specialty')}
                className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand"
              >
                <option value="">{t('gym.browseCoaches.anySpecialty')}</option>
                {specialties.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
            </div>
            <label className="flex items-center gap-2 text-sm text-ink-700">
              <input type="checkbox" checked={onlineOnly}
                onChange={e => setOnlineOnly(e.target.checked)} className="accent-brand-fill" />
              {t('gym.browseCoaches.offersOnline')}
            </label>
          </Card>
        )}

        {loading ? (
          <SkeletonList rows={3} />
        ) : coaches.length === 0 ? (
          <EmptyState icon={<UserSearch className="w-6 h-6 text-brand" />} title={t('gym.browseCoaches.empty')} description={t('gym.browseCoaches.emptyHint')} />
        ) : (
          <div className="space-y-3">
            {coaches.map((c) => (
              <Link key={c.id} to={`/gym/coaches/${c.id}`}>
                <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
                  <div className="w-12 h-12 rounded-full bg-ink-100 flex items-center justify-center text-lg font-bold text-ink-700" aria-hidden>
                    {c.fullName.charAt(0)}
                  </div>
                  <div className="flex-1">
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.ratingCount > 0 && (
                      <div className="flex items-center gap-1 mt-0.5">
                        <StarRating value={c.averageRating ?? 0} size={12} />
                        <span className="text-xs text-ink-400">({c.ratingCount})</span>
                      </div>
                    )}
                    <p className="text-xs text-ink-500">{c.specialtyNames.join(t('common.listSeparator')) || t('gym.browseCoaches.generalFitness')}</p>
                    <p className="text-xs text-ink-500">
                      {c.city}
                      {c.offersOnline ? ` · ${t('client.coachDetail.onlineAvailable')}` : ''}
                    </p>
                  </div>
                </Card>
              </Link>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
