import { useEffect, useState } from 'react'
import { MapPin } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { gymsApi } from '../../api/gyms'
import type { GymResponse } from '../../types'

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
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!gymId) return
    gymsApi.getById(Number(gymId)).then(setGym).finally(() => setLoading(false))
  }, [gymId])

  if (loading) return <Spinner />
  if (!gym) return null

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-full bg-teal-100 flex items-center justify-center
                          text-2xl font-bold text-teal-700 flex-shrink-0">
            {gym.businessName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-bold text-ink-900 text-lg">{gym.businessName}</p>
            <p className="text-sm text-ink-500">{gym.city}</p>
          </div>
        </Card>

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
              className="text-sm font-semibold text-teal-700 inline-flex items-center gap-1.5">
              <MapPin className="w-4 h-4" /> View on Google Maps
            </a>
          </Card>
        )}
      </div>
    </div>
  )
}
