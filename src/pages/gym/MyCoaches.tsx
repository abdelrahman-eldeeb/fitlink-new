import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Users, X, Check, ClipboardList, CalendarClock, CalendarDays } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
import { VerifiedBadge } from '../../components/VerifiedBadge'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse } from '../../types'

/** The gym's affiliated-coach roster. `embedded` drops the page header when
 *  this renders inside the Coaches tabs; `onManageSessions` hands the coach
 *  to the Sessions tab rather than navigating away. */
export function GymMyCoaches({
  embedded = false,
  onManageSessions,
}: {
  embedded?: boolean
  onManageSessions?: (coach: CoachProfileResponse) => void
} = {}) {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [removingId, setRemovingId] = useState<number | null>(null)
  const [confirmingId, setConfirmingId] = useState<number | null>(null)

  function load() {
    if (!profileId) return
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('gym.myCoaches.loadFailed')))
      .finally(() => setLoading(false))
  }
  useEffect(load, [profileId])

  async function handleRemove(coachProfileId: number) {
    if (!profileId) return
    setRemovingId(coachProfileId)
    setError(null)
    try {
      await gymsApi.removeCoach(profileId, coachProfileId)
      showToast(t('gym.myCoaches.removed'))
      setConfirmingId(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.myCoaches.removeFailed'))
    } finally {
      setRemovingId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      {!embedded && <TopHeader title={t('nav.coaches')} subtitle={t('gym.myCoaches.subtitle')} showBack={false} />}
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {!embedded && <TopHeader title={t('nav.coaches')} subtitle={t('gym.myCoaches.subtitle')} showBack={false} />}
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5 pb-6">
        {error && <ErrorBanner message={error} />}
        {coaches.length === 0 ? (
          <EmptyState icon={<Users className="w-6 h-6 text-brand" />} title={t('gym.myCoaches.empty')}
            description={t('gym.myCoaches.emptyHint')}
            action={{ label: t('gym.coaches.browse'), to: '/gym/browse-coaches' }} />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <Card key={c.id}>
                <div className="flex items-center justify-between gap-3">
                  <div className="min-w-0">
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
                      <p className="text-xs text-ink-500 truncate">{c.specialtyNames.join(t('common.listSeparator'))}</p>
                    )}
                    {c.city && <p className="text-xs text-ink-400">{c.city}</p>}
                    <div className="flex gap-3 mt-2">
                      <button onClick={() => navigate('/gym/packages', { state: { coach: c } })}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1">
                        <ClipboardList className="w-3.5 h-3.5" /> {t('gym.myCoaches.generatePackage')}
                      </button>
                      <button
                        onClick={() => onManageSessions
                          ? onManageSessions(c)
                          : navigate('/gym/coaches?tab=sessions', { state: { coach: c } })}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1">
                        <CalendarClock className="w-3.5 h-3.5" /> {t('gym.myCoaches.manageSessions')}
                      </button>
                      {/* Opens the coach's bookings as its own page, the way
                          the coach sees them — not a panel inside Sessions,
                          which is about slots and opening hours. */}
                      <button onClick={() => navigate(`/gym/coaches/${c.id}/bookings`)}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1">
                        <CalendarDays className="w-3.5 h-3.5" /> {t('nav.bookings')}
                      </button>
                    </div>
                  </div>

                  {confirmingId === c.id ? (
                    <div className="flex items-center gap-2 flex-shrink-0">
                      <Button className="h-11 px-3 text-xs" disabled={removingId === c.id}
                        onClick={() => handleRemove(c.id)}>
                        {removingId === c.id ? '…' : (
                          <span className="inline-flex items-center gap-1"><Check className="w-3.5 h-3.5" /> {t('common.confirm')}</span>
                        )}
                      </Button>
                      <button className="p-1 -m-1 text-xs text-ink-500 font-medium" aria-label={t('common.cancel')}
                        onClick={() => setConfirmingId(null)}>
                        <X className="w-4 h-4" />
                      </button>
                    </div>
                  ) : (
                    <button className="py-2 -my-2 text-xs text-red-600 font-semibold flex-shrink-0"
                      onClick={() => setConfirmingId(c.id)}>
                      {t('common.remove')}
                    </button>
                  )}
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
