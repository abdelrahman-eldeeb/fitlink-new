import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { bookingsApi } from '../../api/bookings'
import { paymentsApi } from '../../api/payments'
import { ApiError } from '../../api/client'
import type { BookingResponse } from '../../types'

export function ClientPay() {
  const { bookingId } = useParams()
  const navigate = useNavigate()
  const [booking, setBooking] = useState<BookingResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [paying, setPaying] = useState(false)

  useEffect(() => {
    if (bookingId) bookingsApi.getById(Number(bookingId)).then(setBooking)
  }, [bookingId])

  async function handlePay() {
    if (!booking) return
    setPaying(true)
    setError(null)
    try {
      // No real Paymob SDK wired up yet - this transaction id is a
      // placeholder standing in for whatever Paymob's checkout would
      // actually return. The backend doesn't care what the string is,
      // it just stores it.
      await paymentsApi.pay({
        bookingId: booking.id,
        paymobTransactionId: `dev-txn-${Date.now()}`,
      })
      navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed.')
    } finally {
      setPaying(false)
    }
  }

  if (!booking) return <Spinner />

  return (
    <div className="flex flex-col h-full">
      <TopHeader title="Payment" subtitle="Confirm and pay for your session" />
      <div className="px-5 flex-1 space-y-4">
        {error && <ErrorBanner message={error} />}
        <Card>
          <div className="flex justify-between items-center">
            <span className="text-sm text-ink-500">Total due</span>
            <span className="text-2xl font-bold text-teal-700">EGP {booking.price.toFixed(2)}</span>
          </div>
        </Card>
        <p className="text-xs text-ink-500 px-1">
          Paid through Paymob. No commission is taken by the platform - this goes straight to your
          coach (and their gym, if applicable, per their own agreement).
        </p>
      </div>
      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth disabled={paying} onClick={handlePay}>
          {paying ? 'Processing…' : `Pay EGP ${booking.price.toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
