import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MapPin, View } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { StarRating } from '../../components/StarRating'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import type { GymResponse } from '../../types'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{value}</span>
    </div>
  )
}

export function CoachGymDetail() {
  const { t } = useTranslation()
  const { gymId } = useParams()
  const navigate = useNavigate()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [hasTour, setHasTour] = useState(false)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    gymsApi.getById(id).then(setGym)
      .catch(err => setLoadError(unavailableMessage(err, 'gym', t)
        ?? (err instanceof ApiError ? err.message : t('gym.detail.loadFailed'))))
      .finally(() => setLoading(false))
    // 404 = no published tour: the tour entry simply isn't shown.
    gymsApi.getTour(id).then(tour => setHasTour(tour.areas.length > 0)).catch(() => setHasTour(false))
  }, [gymId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  // Nothing loaded: the reason, under a header that keeps the back button.
  if (!gym) return (
    <div>
      <TopHeader title="" showBack />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
    </div>
  )

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-full bg-surface-tint-2 flex items-center justify-center
                          text-2xl font-bold text-brand flex-shrink-0">
            {gym.businessName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-bold text-ink-900 text-lg">{gym.businessName}</p>
            <p className="text-sm text-ink-500">{gym.city}</p>
            {gym.ratingCount > 0 && (
              <div className="flex items-center gap-1.5 mt-1">
                <StarRating value={gym.averageRating ?? 0} size={13} />
                <span className="text-xs text-ink-400">
                  {gym.averageRating?.toFixed(1)} ({gym.ratingCount})
                </span>
              </div>
            )}
          </div>
        </Card>

        {gym.bio && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('gym.detail.about')}</p>
            <p className="text-sm text-ink-700 leading-relaxed">{gym.bio}</p>
          </Card>
        )}

        {hasTour && (
          <Card>
            <p className="font-semibold text-ink-900 mb-1">{t('client.gymTour.cardTitle')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {t('client.gymTour.cardCoach', { gym: gym.businessName })}
            </p>
            <Button fullWidth onClick={() => navigate(`/coach/gyms/${gym.id}/tour`)}>
              <span className="inline-flex items-center justify-center gap-1.5">
                <View className="w-4 h-4" /> {t('client.gymTour.start')}
              </span>
            </Button>
          </Card>
        )}

        <Card>
          <p className="font-semibold text-ink-900 mb-2">{t('auth.register.gym.address')}</p>
          <InfoRow label={t('gym.detail.building')}     value={gym.buildingNumber} />
          <InfoRow label={t('gym.detail.street')}       value={gym.streetName} />
          <InfoRow label={t('gym.detail.area')}         value={gym.area} />
          <InfoRow label={t('auth.field.city')}         value={gym.city} />
          <InfoRow label={t('auth.field.governorate')}  value={t(`governorate.${gym.governorate}`, { defaultValue: gym.governorate })} />
        </Card>

        {gym.googleMapsUrl && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('gym.detail.location')}</p>
            <a href={gym.googleMapsUrl} target="_blank" rel="noreferrer"
              className="text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <MapPin className="w-4 h-4" /> {t('gym.detail.viewOnMaps')}
            </a>
          </Card>
        )}
      </div>
    </div>
  )
}
