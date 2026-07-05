import { useEffect, useState } from 'react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { sessionTypesApi } from '../../api/sessionTypes'
import { ApiError } from '../../api/client'
import type { AvailabilitySlotResponse } from '../../types'
import type { PricingResponse } from '../../api/sessionTypes'

type SessionType = 'IN_PERSON' | 'ONLINE'
type PayMethod   = 'VISA' | 'CASH'

export function ClientConfirmBooking() {
  const { coachProfileId } = useParams()
  const navigate  = useNavigate()
  const location  = useLocation()
  const { profileId } = useAuth()
  const slot = (location.state as { slot: AvailabilitySlotResponse } | null)?.slot

  const [sessionType,    setSessionType]    = useState<SessionType>('IN_PERSON')
  const [payMethod,      setPayMethod]      = useState<PayMethod>('VISA')
  const [price,          setPrice]          = useState<number | null>(null)
  const [loadingPrice,   setLoadingPrice]   = useState(true)
  const [submitting,     setSubmitting]     = useState(false)
  const [error,          setError]          = useState<string | null>(null)

  useEffect(() => {
    if (!coachProfileId) return
    setLoadingPrice(true)
    sessionTypesApi.getCoachPricing(Number(coachProfileId))
      .then(pricing => {
        const match = pricing.find(p =>
          p.sessionTypeName.toUpperCase().includes(
            sessionType === 'IN_PERSON' ? 'INDIVIDUAL' : 'ONLINE'
          )
        ) ?? pricing[0] ?? null
        setPrice(match ? Number(match.priceEgp) : null)
      })
      .catch(() => setPrice(null))
      .finally(() => setLoadingPrice(false))
  }, [coachProfileId, sessionType])

  if (!slot || !profileId || !coachProfileId) {
    return <ErrorBanner message="Missing booking details — go back and pick a slot." />
  }

  async function handleConfirm() {
    setSubmitting(true); setError(null)
    try {
      const booking = await bookingsApi.createBooking({
        clientProfileId: profileId!,
        availabilitySlotId: slot.id,
        sessionType,
        price: price ?? 0,
      })
      if (payMethod === 'CASH') {
        navigate(`/client/booking-confirmed/${booking.id}?method=cash`, { replace: true })
      } else {
        navigate(`/client/pay/${booking.id}`, { replace: true })
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create booking.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="flex flex-col min-h-screen">
      <TopHeader title="Confirm Booking" />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        {/* Date / time summary */}
        <Card>
          <Row label="Date" value={new Date(slot.slotDate).toLocaleDateString(undefined, {
            weekday: 'short', month: 'short', day: 'numeric',
          })} />
          <Row label="Time" value={`${slot.startTime.slice(0,5)} – ${slot.endTime.slice(0,5)}`} />
        </Card>

        {/* Session type */}
        <Card>
          <p className="text-xs font-medium text-ink-600 mb-2">Session type</p>
          <div className="flex gap-2">
            {(['IN_PERSON','ONLINE'] as SessionType[]).map(t => (
              <button key={t} onClick={() => setSessionType(t)}
                className={`flex-1 h-10 rounded-pill text-sm font-medium border transition-colors ${
                  sessionType === t
                    ? 'bg-teal-600 text-white border-teal-600'
                    : 'border-ink-300 text-ink-700'
                }`}>
                {t === 'IN_PERSON' ? 'In Person' : 'Online'}
              </button>
            ))}
          </div>
        </Card>

        {/* Price */}
        <Card>
          <p className="text-xs font-medium text-ink-600 mb-1">Session price</p>
          {loadingPrice ? (
            <p className="text-sm text-ink-500">Looking up price…</p>
          ) : price !== null ? (
            <p className="text-2xl font-bold text-teal-700">
              EGP {price.toFixed(2)}
            </p>
          ) : (
            <p className="text-sm text-amber-700">Price not set by coach yet — confirm with them directly.</p>
          )}
        </Card>

        {/* Payment method */}
        <Card>
          <p className="text-xs font-medium text-ink-600 mb-3">Payment method</p>
          <div className="flex gap-3">
            <PayMethodCard
              selected={payMethod === 'VISA'}
              onSelect={() => setPayMethod('VISA')}
              icon="💳"
              title="Visa"
              subtitle="Pay online now"
            />
            <PayMethodCard
              selected={payMethod === 'CASH'}
              onSelect={() => setPayMethod('CASH')}
              icon="💵"
              title="Cash"
              subtitle="Pay at session"
            />
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth disabled={submitting || loadingPrice} onClick={handleConfirm}>
          {submitting
            ? 'Booking…'
            : payMethod === 'CASH'
              ? 'Book (Pay by Cash)'
              : `Proceed to Payment`}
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

function PayMethodCard({
  selected, onSelect, icon, title, subtitle
}: { selected: boolean; onSelect: () => void; icon: string; title: string; subtitle: string }) {
  return (
    <button onClick={onSelect}
      className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2 transition-colors ${
        selected ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
      }`}>
      <span className="text-xl">{icon}</span>
      <span className={`text-sm font-semibold ${selected ? 'text-teal-700' : 'text-ink-900'}`}>{title}</span>
      <span className="text-xs text-ink-500">{subtitle}</span>
    </button>
  )
}
