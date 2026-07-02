import { useState } from 'react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { AvailabilitySlotResponse, SessionType } from '../../types'

export function ClientConfirmBooking() {
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const { profileId } = useAuth()
  const slot = (location.state as { slot: AvailabilitySlotResponse } | null)?.slot

  const [sessionType, setSessionType] = useState<SessionType>('IN_PERSON')
  const [price, setPrice] = useState('500')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (!slot || !profileId || !coachProfileId) {
    return <ErrorBanner message="Missing booking details - go back and pick a slot again." />
  }

  async function handleConfirm() {
    setSubmitting(true)
    setError(null)
    try {
      const booking = await bookingsApi.createBooking({
        clientProfileId: profileId!,
        availabilitySlotId: slot.id,
        sessionType,
        price: Number(price),
      })
      navigate(`/client/pay/${booking.id}`, { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create booking.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="flex flex-col h-full">
      <TopHeader title="Confirm Booking" subtitle="Review your booking details" />
      <div className="px-5 flex-1 space-y-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <Row label="Date" value={new Date(slot.slotDate).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })} />
          <Row label="Time" value={`${slot.startTime.slice(0, 5)} - ${slot.endTime.slice(0, 5)}`} />
        </Card>

        <Card>
          <p className="text-sm font-medium text-ink-700 mb-2">Session type</p>
          <div className="flex gap-2">
            {(['IN_PERSON', 'ONLINE'] as SessionType[]).map((t) => (
              <button
                key={t}
                onClick={() => setSessionType(t)}
                className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                  sessionType === t ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
                }`}
              >
                {t === 'IN_PERSON' ? 'In Person' : 'Online'}
              </button>
            ))}
          </div>
        </Card>

        <Card>
          <p className="text-sm font-medium text-ink-700 mb-2">Session price (EGP)</p>
          <input
            type="number"
            min="0"
            value={price}
            onChange={(e) => setPrice(e.target.value)}
            className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-teal-500"
          />
          <p className="text-xs text-ink-500 mt-1.5">
            Confirm the price agreed with your coach - this isn't auto-filled yet.
          </p>
        </Card>
      </div>
      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth disabled={submitting} onClick={handleConfirm}>
          {submitting ? 'Booking…' : 'Proceed to Payment'}
        </Button>
      </div>
    </div>
  )
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between text-sm py-1.5">
      <span className="text-ink-500">{label}</span>
      <span className="font-medium text-ink-900">{value}</span>
    </div>
  )
}
