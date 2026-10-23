import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MapPin, Star, View } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { PhotoHero } from '../../components/CoachUI'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { StarRating } from '../../components/StarRating'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import type { GymResponse } from '../../types'
import { safeExternalUrl } from '../../lib/safeUrl'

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

        <div className="-mx-5">
          <PhotoHero image={gym.coverImage} aspect="4 / 3">
            <p className="text-display text-white">{gym.businessName}</p>
            <p className="text-body text-white/85 mt-1 truncate">{[gym.area, gym.city].filter(Boolean).join(' · ')}</p>
            {gym.ratingCount > 0 && (
              <p className="mt-2 inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                <Star className="w-4 h-4 text-rating fill-current" aria-hidden />
                <bdi className="tabular-nums">{gym.averageRating?.toFixed(1)}</bdi>
                <span className="font-normal text-white/75">({gym.ratingCount})</span>
              </p>
            )}
          </PhotoHero>
        </div>

        {gym.bio && (
          <section>
            <h2 className="text-h2 text-ink-900">{t('gym.detail.about')}</h2>
            <p className="text-body text-ink-700 mt-2 whitespace-pre-line" dir="auto">{gym.bio}</p>
          </section>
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

        {safeExternalUrl(gym.googleMapsUrl) && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('gym.detail.location')}</p>
            <a href={safeExternalUrl(gym.googleMapsUrl) ?? undefined} target="_blank" rel="noreferrer"
              className="text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <MapPin className="w-4 h-4" /> {t('gym.detail.viewOnMaps')}
            </a>
          </Card>
        )}
      </div>
    </div>
  )
}
