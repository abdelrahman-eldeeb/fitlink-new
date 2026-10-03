import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Users, ClipboardList, CalendarClock, CalendarDays, MoreHorizontal, Star, UserMinus } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { ConfirmModal } from '../../components/ConfirmModal'
import { Initials, Sheet, SheetAction } from '../../components/CoachUI'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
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
  // The coach whose ⋯ menu is open.
  const [menuFor, setMenuFor] = useState<CoachProfileResponse | null>(null)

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
          <ul>
            {coaches.map(c => (
              <li key={c.id} className="py-3.5 border-b border-ink-100 last:border-0">
                <div className="flex items-start gap-3">
                  {c.photoImage
                    ? <img src={c.photoImage} alt="" className="w-11 h-11 rounded-[14px] object-cover shrink-0" />
                    : <Initials name={c.fullName} />}
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-1.5">
                      <p className="font-semibold text-ink-900 truncate">{c.fullName}</p>
                      {c.isVerifiedTopCoach && <VerifiedBadge />}
                    </div>
                    <p className="text-xs text-ink-500 mt-0.5 flex flex-wrap items-center gap-x-2">
                      {c.ratingCount > 0 && (
                        <span className="inline-flex items-center gap-0.5 text-ink-700 font-semibold">
                          <Star className="w-3 h-3 text-brand fill-current" aria-hidden />
                          {(c.averageRating ?? 0).toFixed(1)}
                          <span className="font-normal text-ink-500">({c.ratingCount})</span>
                        </span>
                      )}
                      {c.specialtyNames.length > 0 && <span className="truncate">{c.specialtyNames.join(t('common.listSeparator'))}</span>}
                      {c.city && <span>{c.city}</span>}
                    </p>
                    {/* Sessions is what the gym does with a coach most; bookings
                        open as their own page, the way the coach sees them. */}
                    <div className="flex flex-wrap items-center gap-x-4 mt-2">
                      <button
                        onClick={() => onManageSessions
                          ? onManageSessions(c)
                          : navigate('/gym/coaches?tab=sessions', { state: { coach: c, view: 'sessions' } })}
                        className="h-8 text-sm text-brand font-semibold inline-flex items-center gap-1.5 whitespace-nowrap">
                        <CalendarClock className="w-4 h-4" aria-hidden /> {t('gym.myCoaches.manageSessions')}
                      </button>
                      <button onClick={() => navigate(`/gym/coaches/${c.id}/bookings`)}
                        className="h-8 text-sm text-ink-700 font-semibold inline-flex items-center gap-1.5 whitespace-nowrap">
                        <CalendarDays className="w-4 h-4 text-ink-500" aria-hidden /> {t('nav.bookings')}
                      </button>
                      {/* The coach's in-person packages — moved here from the
                          Coaches Manage list (owner, 2026-10-03). */}
                      <button onClick={() => navigate('/gym/packages', { state: { coach: c } })}
                        className="h-8 text-sm text-ink-700 font-semibold inline-flex items-center gap-1.5 whitespace-nowrap">
                        <ClipboardList className="w-4 h-4 text-ink-500" aria-hidden /> {t('gym.myCoaches.packages')}
                      </button>
                    </div>
                  </div>
                  <button type="button" onClick={() => setMenuFor(c)}
                    aria-label={t('coachUi.more')}
                    className="w-10 h-10 -me-2 shrink-0 flex items-center justify-center text-ink-500 rounded-full active:bg-ink-100">
                    <MoreHorizontal className="w-5 h-5" aria-hidden />
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>

      {menuFor && (
        <Sheet label={menuFor.fullName} onClose={() => setMenuFor(null)}>
          <p className="text-base font-bold text-ink-900 mb-1 truncate">{menuFor.fullName}</p>
          <SheetAction danger icon={<UserMinus className="w-5 h-5" />} label={t('common.remove')}
            onClick={() => { setConfirmingId(menuFor.id); setMenuFor(null) }} />
        </Sheet>
      )}

      <ConfirmModal
        open={confirmingId !== null}
        title={t('gym.myCoaches.removeTitle', { name: coaches.find(c => c.id === confirmingId)?.fullName ?? '' })}
        message={t('gym.myCoaches.removeMessage')}
        confirmLabel={t('common.remove')}
        destructive
        busy={removingId !== null}
        onCancel={() => setConfirmingId(null)}
        onConfirm={() => { if (confirmingId !== null) handleRemove(confirmingId) }}
      />
    </div>
  )
}
