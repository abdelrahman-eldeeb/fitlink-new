import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useParams, Link } from 'react-router-dom'
import { Button } from '../../components/Button'
import { BookingSummary } from '../../components/BookingSummary'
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
        {/* The confirmation moment: the mark settles in and its check draws
            once (fl-confirm); reduced motion shows it finished. */}
        <div className="w-20 h-20 rounded-full bg-success-fill text-white flex items-center justify-center mb-6 fl-pop">
          <svg viewBox="0 0 24 24" width="40" height="40" fill="none" stroke="currentColor" strokeWidth="2.5"
            strokeLinecap="round" strokeLinejoin="round" className="fl-confirm" aria-hidden>
            <path d="M5 12.5l4.5 4.5L19 7.5" pathLength={1} />
          </svg>
        </div>
        <h1 className="text-display text-ink-900">{t('client.bookingConfirmed.title')}</h1>
        <p className="text-body text-ink-500 mt-2 max-w-[19rem]">{t('client.bookingConfirmed.subtitle')}</p>

        <div className="w-full mt-8 text-start">
          <BookingSummary rows={[
            { label: t('booking.summary.who'), value: coachName },
            { label: t('client.confirmBooking.sessionType'), value: t(booking.sessionType.includes('ONLINE') ? 'client.bookingConfirmed.onlineSession' : 'client.bookingConfirmed.inPersonSession') },
            { label: t('client.classPay.date'), value: fmt.date(booking.scheduledStart, { weekday: 'long', month: 'long', day: 'numeric' }) },
            { label: t('client.classPay.time'), value: <bdi className="tabular-nums">{fmt.time(booking.scheduledStart, { hour: '2-digit', minute: '2-digit' })}</bdi> },
          ]} total={{ label: t('booking.summary.total'), value: <bdi>{fmt.egp(booking.price)}</bdi> }} />
        </div>
      </div>

      <div className="space-y-3">
        <Link to="/client/bookings">
          <Button fullWidth>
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
