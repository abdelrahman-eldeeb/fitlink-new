import { useEffect, useState } from 'react'
import { CreditCard } from 'lucide-react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { BookingResponse } from '../../types'

interface PendingBooking {
  clientProfileId: number
  availabilitySlotId: number
  sessionType: string
  price: number
  promoCode?: string | null
  randomCoach?: boolean | null
}

interface PendingState {
  pendingBooking: PendingBooking
  displayPrice: number
  sessionLabel: string
}

export function ClientPay() {
  const { bookingId } = useParams()
  const navigate      = useNavigate()
  const location      = useLocation()

  const isPending = bookingId === 'pending'
  const pendingState = isPending ? (location.state as PendingState | null) : null

  const [booking, setBooking]   = useState<BookingResponse | null>(null)
  const [loading, setLoading]   = useState(!isPending)
  const [paying,  setPaying]    = useState(false)
  const [error,   setError]     = useState<string | null>(null)

  useEffect(() => {
    if (isPending || !bookingId) return
    bookingsApi.getById(Number(bookingId))
      .then(setBooking)
      .catch(() => setError('Booking not found.'))
      .finally(() => setLoading(false))
  }, [bookingId])

  async function handlePay() {
    setPaying(true); setError(null)
    try {
      if (isPending && pendingState) {
        // Visa: payment simulated — create booking now that payment is "done"
        const newBooking = await bookingsApi.createBooking(pendingState.pendingBooking)
        navigate(`/client/booking-confirmed/${newBooking.id}`, { replace: true })
      } else if (booking) {
        // Legacy: booking already exists (e.g. class pay)
        navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally { setPaying(false) }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (loading) return (
    <div>
      <TopHeader title="Payment" />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  // Data to display
  const displayPrice = isPending
    ? pendingState?.displayPrice ?? 0
    : booking?.price ?? 0
  const sessionLabel = isPending
    ? pendingState?.sessionLabel
    : booking?.sessionType

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title="Payment" />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="text-sm text-ink-500 mb-1">Session</p>
          <p className="font-semibold text-ink-900">{sessionLabel}</p>
        </Card>

        <Card>
          <p className="text-sm text-ink-500 mb-1">Total due</p>
          <p className="text-3xl font-bold text-teal-700">
            EGP {Number(displayPrice).toFixed(2)}
          </p>
        </Card>

        <Card className="flex items-center gap-3 bg-ink-50">
          <CreditCard className="w-6 h-6 text-teal-600 flex-shrink-0" />
          <div>
            <p className="text-sm font-semibold text-ink-900">Visa — Online payment</p>
            <p className="text-xs text-ink-500">Processed securely via Paymob</p>
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={paying} onClick={handlePay}>
          {paying ? 'Processing…' : `Pay EGP ${Number(displayPrice).toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
