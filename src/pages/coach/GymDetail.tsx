import { useEffect, useState } from 'react'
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
import type { GymResponse, GymAreaResponse } from '../../types'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{value}</span>
    </div>
  )
}

export function CoachGymDetail() {
  const { gymId } = useParams()
  const navigate = useNavigate()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [tourAreas, setTourAreas] = useState<GymAreaResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    gymsApi.getById(id).then(setGym)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load this gym.'))
      .finally(() => setLoading(false))
    gymsApi.listAreas(id).then(setTourAreas).catch(() => {})
  }, [gymId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (!gym) return null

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
            <p className="font-semibold text-ink-900 mb-2">About this gym</p>
            <p className="text-sm text-ink-700 leading-relaxed">{gym.bio}</p>
          </Card>
        )}

        {tourAreas.length > 0 && (
          <Card>
            <p className="font-semibold text-ink-900 mb-1">360° Tour</p>
            <p className="text-sm text-ink-500 mb-3">
              {tourAreas.length} area{tourAreas.length !== 1 ? 's' : ''} to explore before you apply or visit.
            </p>
            <Button fullWidth onClick={() => navigate(`/coach/gyms/${gym.id}/tour`)}>
              <span className="inline-flex items-center justify-center gap-1.5">
                <View className="w-4 h-4" /> Start 360° Tour
              </span>
            </Button>
          </Card>
        )}

        <Card>
          <p className="font-semibold text-ink-900 mb-2">Address</p>
          <InfoRow label="Building"     value={gym.buildingNumber} />
          <InfoRow label="Street"       value={gym.streetName} />
          <InfoRow label="Area"         value={gym.area} />
          <InfoRow label="City"         value={gym.city} />
          <InfoRow label="Governorate"  value={gym.governorate} />
        </Card>

        {gym.googleMapsUrl && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">Location</p>
            <a href={gym.googleMapsUrl} target="_blank" rel="noreferrer"
              className="text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <MapPin className="w-4 h-4" /> View on Google Maps
            </a>
          </Card>
        )}
      </div>
    </div>
  )
}
