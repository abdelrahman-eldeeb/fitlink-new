import { useEffect, useState } from 'react'
import { CreditCard, Banknote } from 'lucide-react'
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

interface ConfirmState {
  slot: AvailabilitySlotResponse
  sessionType: string   // INDIVIDUAL | ONLINE | ASSESSMENT_IN_PERSON | ASSESSMENT_ONLINE
  sessionLabel: string  // human-readable label
}

const SESSION_TYPE_LABELS: Record<string, string> = {
  INDIVIDUAL:           'Individual (In Person)',
  ONLINE:               'Online',
  ASSESSMENT_IN_PERSON: 'Assessment (In Person)',
  ASSESSMENT_ONLINE:    'Assessment (Online)',
  IN_PERSON:            'In Person',
}

type PayMethod = 'VISA' | 'CASH'

export function ClientConfirmBooking() {
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const { profileId } = useAuth()

  const state = location.state as ConfirmState | null
  const slot         = state?.slot
  const sessionType  = state?.sessionType
  const sessionLabel = state?.sessionLabel ?? SESSION_TYPE_LABELS[sessionType ?? ''] ?? sessionType

  const [price, setPrice]             = useState<number | null>(null)
  const [loadingPrice, setLoadingPrice] = useState(true)
  const [payMethod, setPayMethod]     = useState<PayMethod>('VISA')
  const [submitting, setSubmitting]   = useState(false)
  const [error, setError]             = useState<string | null>(null)

  useEffect(() => {
    if (!coachProfileId) return
    sessionTypesApi.getCoachPricing(Number(coachProfileId))
      .then(pricing => {
        const isOnline = sessionType?.includes('ONLINE')
        const match = pricing.find(p =>
          isOnline
            ? p.sessionTypeName.toUpperCase().includes('ONLINE')
            : p.sessionTypeName.toUpperCase().includes('INDIVIDUAL')
              || p.sessionTypeName.toUpperCase().includes('PERSON')
        ) ?? pricing[0] ?? null
        setPrice(match ? Number(match.priceEgp) : null)
      })
      .catch(() => setPrice(null))
      .finally(() => setLoadingPrice(false))
  }, [coachProfileId, sessionType])

  if (!slot || !profileId || !coachProfileId || !sessionType) {
    return <ErrorBanner message="Missing booking details — go back and pick a slot again." />
  }

  async function handleConfirm() {
    setSubmitting(true); setError(null)
    try {
      if (payMethod === 'CASH') {
        // Cash: create booking now — no payment needed
        const booking = await bookingsApi.createBooking({
          clientProfileId: profileId!,
          availabilitySlotId: slot!.id,
          sessionType: sessionType!,
          price: price ?? 0,
        })
        navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
      } else {
        // Visa: go to payment page FIRST — booking is created only after payment succeeds
        navigate(`/client/pay/pending`, {
          replace: true,
          state: {
            pendingBooking: {
              clientProfileId: profileId,
              availabilitySlotId: slot!.id,
              sessionType,
              price: price ?? 0,
            },
            displayPrice: price ?? 0,
            sessionLabel,
          },
        })
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not book.')
    } finally { setSubmitting(false) }
  }

  return (
    <div className="flex flex-col min-h-screen">
      <TopHeader title="Confirm Booking" />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <Row label="Date" value={new Date(slot.slotDate).toLocaleDateString(undefined, {
            weekday: 'short', month: 'short', day: 'numeric',
          })} />
          <Row label="Time" value={`${String(slot.startTime).slice(0,5)} – ${String(slot.endTime).slice(0,5)}`} />
          <Row label="Session type" value={sessionLabel} />
        </Card>

        <Card>
          <p className="text-xs font-medium text-ink-600 mb-1">Session price</p>
          {loadingPrice ? (
            <p className="text-sm text-ink-500">Looking up price…</p>
          ) : price !== null ? (
            <p className="text-2xl font-bold text-teal-700">EGP {price.toFixed(2)}</p>
          ) : (
            <p className="text-sm text-amber-700">Price not set by coach — confirm directly.</p>
          )}
        </Card>
        <Card>
          <p className="text-xs font-medium text-ink-600 mb-3">Payment method</p>
          <div className="flex gap-3">
            {(['VISA', 'CASH'] as PayMethod[]).map(m => (
              <button key={m} onClick={() => setPayMethod(m)}
                className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                            transition-colors ${
                  payMethod === m ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                }`}>
                {m === 'VISA'
                  ? <CreditCard className="w-5 h-5 text-teal-600" />
                  : <Banknote className="w-5 h-5 text-teal-600" />}
                <span className={`text-sm font-semibold ${payMethod === m ? 'text-teal-700' : 'text-ink-900'}`}>
                  {m === 'VISA' ? 'Visa' : 'Cash'}
                </span>
                <span className="text-xs text-ink-500">
                  {m === 'VISA' ? 'Pay online now' : 'Pay at session'}
                </span>
              </button>
            ))}
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth disabled={submitting || loadingPrice} onClick={handleConfirm}>
          {submitting ? 'Booking…' : payMethod === 'CASH' ? 'Book (Pay by Cash)' : 'Proceed to Payment'}
        </Button>
      </div>
    </div>
  )
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between text-sm py-1.5 border-b border-ink-100 last:border-0">
      <span className="text-ink-500">{label}</span>
      <span className="font-medium text-ink-900">{value}</span>
    </div>
  )
}
