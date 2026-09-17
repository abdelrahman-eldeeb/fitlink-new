import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Dumbbell, SlidersHorizontal } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { StatusBadge } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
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
  const [showRefine, setShowRefine] = useState(false)
  const [minGymRating, setMinGymRating] = useState<number | ''>('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const hasFilters = city.trim() !== '' || specialtyId !== '' || minGymRating !== ''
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

  return (
    <div>
      {!embedded && <TopHeader title={t('coach.jobBoard.title')} subtitle={t('coach.jobBoard.subtitle')} showBack={false} />}
      <div className="px-5">
        {/* Specialty is the primary search — it's a bounded list, so a picker
            beats free text. City is a narrowing filter, so it sits in Refine. */}
        <select
          value={specialtyId}
          onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}
          aria-label={t('coach.jobBoard.anySpecialty')}
          className="w-full h-11 px-4 mb-3 rounded-pill border border-ink-300 text-sm bg-surface
                     outline-none focus:border-border-brand"
        >
          <option value="">{t('coach.jobBoard.anySpecialty')}</option>
          {specialties.map((s) => (
            <option key={s.id} value={s.id}>{s.name}</option>
          ))}
        </select>

        <button onClick={() => setShowRefine(v => !v)}
          className="-mt-2 mb-1 py-2 text-xs text-brand font-semibold inline-flex items-center gap-1">
          <SlidersHorizontal className="w-3.5 h-3.5" /> {t('client.explore.refine')}
        </button>

        {showRefine && (
          <Card className="mb-4 space-y-3">
            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">{t('auth.field.city')}</p>
              <input
                value={city}
                onChange={(e) => setCity(e.target.value)}
                placeholder={t('governorate.Alexandria')}
                aria-label={t('auth.field.city')}
                className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand"
              />
            </div>
            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">{t('coach.jobBoard.minRating')}</p>
              <select
                value={minGymRating}
                onChange={(e) => setMinGymRating(e.target.value ? Number(e.target.value) : '')}
                aria-label={t('coach.jobBoard.minRating')}
                className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand"
              >
                <option value="">{t('coach.jobBoard.anyRating')}</option>
                {[3, 3.5, 4, 4.5].map(r => (
                  <option key={r} value={r}>{t('coach.jobBoard.ratingAtLeast', { rating: r })}</option>
                ))}
              </select>
            </div>
          </Card>
        )}

        <Button fullWidth className="h-11 mb-4" onClick={runSearch}>
          {t('common.search')}
        </Button>

        {error && <ErrorBanner message={error} />}

        {loading ? (
          <SkeletonList rows={3} />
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
          <div className="space-y-3">
            {positions.map((p) => {
              const myApp = applicationFor(p.id)
              return (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{p.title}</p>
                      <Link to={`/coach/gyms/${p.gymId}`} className="text-xs text-brand font-medium">
                        {p.gymName}
                      </Link>
                      <div className="flex items-center gap-2 mt-0.5">
                        {p.gymCity && <p className="text-xs text-ink-500">{p.gymCity}</p>}
                        {p.gymAverageRating != null && (
                          <div className="flex items-center gap-1">
                            <StarRating value={p.gymAverageRating} size={11} />
                            <span className="text-xs text-ink-400">{p.gymAverageRating.toFixed(1)}</span>
                          </div>
                        )}
                      </div>
                      {p.specialtyName && <p className="text-xs text-ink-500">{p.specialtyName}</p>}
                    </div>
                    <span className="text-xs text-ink-500">{p.acceptedCount}/{p.requiredCount} filled</span>
                  </div>
                  {myApp ? (
                    <StatusBadge status={myApp.status} />
                  ) : (
                    <Button
                      fullWidth
                      className="mt-3 h-10"
                      disabled={applyingId === p.id}
                      onClick={() => handleApply(p.id)}
                    >
                      {applyingId === p.id ? t('coach.jobBoard.applying') : t('coach.jobBoard.apply')}
                    </Button>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
