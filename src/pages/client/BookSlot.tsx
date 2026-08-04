import { useEffect, useState } from 'react'
import { Calendar } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { AvailabilitySlotResponse } from '../../types'

export function ClientBookSlot() {
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [selected, setSelected] = useState<AvailabilitySlotResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!coachProfileId) return
    bookingsApi
      .listOpenSlots(Number(coachProfileId))
      .then(setSlots)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load open slots.'))
      .finally(() => setLoading(false))
  }, [coachProfileId, reloadKey])

  // Group slots by date so they render like the mockup's calendar + time grid.
  const byDate = slots.reduce<Record<string, AvailabilitySlotResponse[]>>((acc, slot) => {
    acc[slot.slotDate] = acc[slot.slotDate] ?? []
    acc[slot.slotDate].push(slot)
    return acc
  }, {})

  return (
    <div className="flex flex-col h-full">
      <TopHeader title="Select Date & Time" subtitle="Pick an open slot this coach has set" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 flex-1">
        {loading ? (
          <SkeletonList rows={3} />
        ) : slots.length === 0 ? (
          <EmptyState icon={<Calendar className="w-6 h-6 text-teal-600" />} title="No open slots"
            description="This coach hasn't opened any availability yet."
            action={{ label: 'Find another coach', to: '/client/explore' }} />
        ) : (
          Object.entries(byDate).map(([date, daySlots]) => (
            <div key={date} className="mb-5">
              <p className="font-semibold text-ink-900 mb-2">
                {new Date(date).toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' })}
              </p>
              <div className="grid grid-cols-3 gap-2">
                {daySlots.map((slot) => (
                  <button
                    key={slot.id}
                    onClick={() => setSelected(slot)}
                    className={`h-11 rounded-pill text-sm font-medium border ${
                      selected?.id === slot.id
                        ? 'bg-teal-600 text-white border-teal-600'
                        : 'border-ink-300 text-ink-700'
                    }`}
                  >
                    {slot.startTime.slice(0, 5)}
                  </button>
                ))}
              </div>
            </div>
          ))
        )}
      </div>
      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button
          fullWidth
          disabled={!selected}
          onClick={() => navigate(`/client/coach/${coachProfileId}/confirm`, { state: { slot: selected } })}
        >
          Continue
        </Button>
      </div>
    </div>
  )
}
