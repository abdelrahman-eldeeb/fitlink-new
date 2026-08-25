import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { useParams, Link } from 'react-router-dom'
import { Button } from '../../components/Button'
import { SkeletonList } from '../../components/Skeleton'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import type { BookingResponse } from '../../types'

export function ClientBookingConfirmed() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { bookingId } = useParams()
  const [booking, setBooking] = useState<BookingResponse | null>(null)
  const [coachName, setCoachName] = useState('')

  useEffect(() => {
    if (!bookingId) return
    bookingsApi.getById(Number(bookingId)).then(async (b) => {
      setBooking(b)
      const coach = await coachesApi.getById(b.coachProfileId)
      setCoachName(coach.fullName)
    })
  }, [bookingId])

  if (!booking) return <div className="px-5 pt-6"><SkeletonList rows={2} /></div>

  return (
    <div className="flex flex-col h-full px-6 pt-16 pb-8">
      <div className="flex-1 flex flex-col items-center text-center">
        <div className="w-16 h-16 rounded-full border-2 border-border-brand flex items-center justify-center text-brand mb-5">
          <Check className="w-8 h-8" />
        </div>
        <h1 className="text-xl font-bold text-ink-900">{t('client.bookingConfirmed.title')}</h1>
        <p className="text-sm text-ink-500 mt-1">{t('client.bookingConfirmed.subtitle')}</p>

        <div className="w-full bg-ink-100 rounded-card p-4 mt-6 text-start">
          <p className="font-semibold text-ink-900">{coachName}</p>
          <p className="text-sm text-ink-500">
            {t(booking.sessionType.includes('ONLINE') ? 'client.bookingConfirmed.onlineSession' : 'client.bookingConfirmed.inPersonSession')}
          </p>
          <p className="text-sm text-ink-700 mt-2">
            {fmt.date(booking.scheduledStart, {
              weekday: 'long',
              month: 'long',
              day: 'numeric',
            })}
          </p>
          <p className="text-sm text-ink-700">
            {fmt.time(booking.scheduledStart, { hour: '2-digit', minute: '2-digit' })}
          </p>
          <p className="text-sm font-semibold text-brand mt-2">{fmt.egp(booking.price)}</p>
        </div>
      </div>

      <div className="space-y-3">
        <Link to="/client/bookings">
          <Button variant="outline" fullWidth>
            {t('client.bookingConfirmed.viewBookings')}
          </Button>
        </Link>
        <Link to="/client/home">
          <Button variant="ghost" fullWidth>
            {t('client.bookingConfirmed.backHome')}
          </Button>
        </Link>
      </div>
    </div>
  )
}
