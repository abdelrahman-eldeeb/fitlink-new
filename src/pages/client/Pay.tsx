import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { CardPaymentScreen } from '../../components/CardPaymentScreen'
import { SkeletonList } from '../../components/Skeleton'
import { bookingsApi } from '../../api/bookings'
import { schedulesApi } from '../../api/schedules'
import { penaltyApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import type { BookingResponse } from '../../types'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'

interface PendingBooking {
  clientProfileId: number
  availabilitySlotId: number
  sessionType: string
  price: number
  promoCode?: string | null
  randomCoach?: boolean | null
}

/** A class place, paid for the same way a session is. */
interface PendingClass {
  classScheduleId: number
  clientProfileId: number
  promoCode?: string | null
}

/** An outstanding penalty balance. Card-only by rule — there is no desk to
 *  hand a fee to, which is why this screen never offers cash. */
interface PendingPenalty {
  clientProfileId: number
}

/**
 * What this payment is for. Exactly one of the three is set: the screen is
 * identical either way — Visa, one amount, one button — and only what happens
 * on success differs.
 */
interface PendingState {
  pendingBooking?: PendingBooking
  pendingClass?: PendingClass
  pendingPenalty?: PendingPenalty
  displayPrice: number
  sessionLabel: string
}

export function ClientPay() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const { bookingId } = useParams()
  const navigate      = useNavigate()
  const location      = useLocation()

  // 'pending' (a session), 'class' and 'penalty' are all pay-first flows whose
  // state rides in on the navigation; a numeric id is an existing booking.
  const isPending = bookingId === 'pending' || bookingId === 'class' || bookingId === 'penalty'
  const pendingState = isPending ? (location.state as PendingState | null) : null

  const [booking, setBooking]   = useState<BookingResponse | null>(null)
  const [loading, setLoading]   = useState(!isPending)

  useEffect(() => {
    if (isPending || !bookingId) return
    bookingsApi.getById(Number(bookingId))
      .then(setBooking)
      .catch(() => {})
      .finally(() => setLoading(false))
  }, [bookingId])

  /** The screen is the same for all four; only what a successful charge does
   *  differs. Errors bubble to CardPaymentScreen, which owns the banner.
   *
   *  No idempotency.reset() here, and none is needed: there is no catch to put
   *  it in, and a retry from this screen sends the same body — the server
   *  released the claim when the first attempt failed, so it runs cleanly. The
   *  key still does its job on the case that matters, a double tap while the
   *  first request is in flight. */
  async function handlePay() {
    if (pendingState?.pendingBooking) {
      // Visa: payment simulated — create booking now that payment is "done"
      const newBooking = await bookingsApi.createBooking(pendingState.pendingBooking, idempotency.next())
      navigate(`/client/booking-confirmed/${newBooking.id}`, { replace: true })
    } else if (pendingState?.pendingClass) {
      const c = pendingState.pendingClass
      await schedulesApi.register(c.classScheduleId, {
        clientProfileId: c.clientProfileId,
        promoCode: c.promoCode ?? null,
        paymentMethod: 'VISA',
      }, idempotency.next())
      navigate('/client/bookings', { replace: true })
    } else if (pendingState?.pendingPenalty) {
      await penaltyApi.payOff(pendingState.pendingPenalty.clientProfileId)
      navigate('/client/credit', { replace: true })
    } else if (booking) {
      // Legacy: booking already exists (e.g. class pay)
      navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
    }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (loading) return (
    <div>
      <TopHeader title={t('client.pay.title')} />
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
    <CardPaymentScreen
      title={t('client.pay.title')}
      description={t(pendingState?.pendingPenalty ? 'client.pay.payingOff'
        : pendingState?.pendingClass ? 'client.pay.class' : 'client.pay.session')}
      label={sessionLabel ?? ''}
      amount={Number(displayPrice)}
      onPay={handlePay}
    />
  )
}
