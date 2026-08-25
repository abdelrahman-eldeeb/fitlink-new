import { useEffect, useState } from 'react'
import { useFormat } from '../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar } from 'lucide-react'
import { Card } from './Card'
import { StatusBadge } from './Badge'
import { EmptyState } from './EmptyState'
import { SkeletonList } from './Skeleton'
import { ClientSearchField, DayFilter, ALL_DAYS } from './ListFilters'
import { matchesName, dayKey } from '../lib/lifecycle'
import { bookingsApi } from '../api/bookings'
import type { BookingResponse } from '../types'

function formatEGP(price: number | string): string {
  return `EGP ${parseFloat(String(price)).toFixed(2)}`
}

function isPast(str: string) { return new Date(str) < new Date() }

/** deliveryMode is the slot's own flag; sessionType is the fallback for
 *  bookings taken before it existed, where only the legacy IN_PERSON value
 *  is in-person. Same rule the coach's and client's lists use. */
function isOnline(b: BookingResponse) {
  return b.deliveryMode ? b.deliveryMode === 'ONLINE' : b.sessionType.includes('ONLINE')
}

type StatusTab = 'upcoming' | 'pending' | 'completed'

const TABS: StatusTab[] = ['upcoming', 'pending', 'completed']

/**
 * One coach's in-person sessions, laid out the way the coach's own Bookings
 * page lays them out — same three tabs, same card.
 *
 * In-person only: those are the ones that happen on the gym's floor, using its
 * room and its equipment. An online session is between the coach and the client
 * wherever the two of them are, so it isn't the gym's to look at.
 *
 * Read-only. A gym needs to see what its roster is running and what it's worth;
 * completing, cancelling, rescheduling and writing the workout plan stay with
 * the coach and the client, who are the ones in the session.
 */
export function CoachBookingsList({ coachProfileId }: { coachProfileId: number }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')
  const [query, setQuery] = useState('')
  const [day, setDay] = useState<string>(ALL_DAYS)

  useEffect(() => {
    let live = true
    setLoading(true)
    bookingsApi.listForCoach(coachProfileId)
      .then(list => { if (live) setBookings(list) })
      .catch(() => { if (live) setBookings([]) })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [coachProfileId])

  /* Same split the coach sees: still to come, started but not wrapped up, and
     everything finished. Without the coach's own "marked done" flag — that is
     local to their device, so from here a past confirmed session simply reads
     as still pending. */
  const inTab = bookings.filter(b => {
    if (isOnline(b)) return false
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && !isPast(b.scheduledStart)
    }
    if (statusTab === 'pending') {
      return b.status === 'CONFIRMED' && isPast(b.scheduledStart)
    }
    return b.status === 'COMPLETED' || b.status === 'CANCELLED'
  })

  const days = [...new Set(inTab.map(b => dayKey(b.scheduledStart)).filter(Boolean))].sort()
  const filtered = inTab.filter(b =>
    matchesName(b.clientFullName, query)
    && (day === ALL_DAYS || dayKey(b.scheduledStart) === day))

  return (
    <div>
      <div className="flex gap-2 mb-3">
        {TABS.map(s => (
          /* Day resets with the tab — the days on offer differ per tab. */
          <button key={s} onClick={() => { setStatusTab(s); setDay(ALL_DAYS) }}
            className={`flex-1 h-10 rounded-pill text-xs font-medium border transition-colors ${
              statusTab === s
                ? 'bg-brand-fill text-on-fill border-border-brand'
                : 'border-ink-200 text-ink-600'
            }`}>
            {t(`bookings.tab.${s}`)}
          </button>
        ))}
      </div>

      {inTab.length > 0 && (
        <div className="space-y-2 mb-3">
          <ClientSearchField value={query} onChange={setQuery} />
          {days.length > 0 && <DayFilter value={day} onChange={setDay} days={days} />}
        </div>
      )}

      {loading ? (
        <SkeletonList rows={2} />
      ) : filtered.length === 0 ? (
        inTab.length > 0 ? (
          <EmptyState
            icon={<Calendar className="w-6 h-6 text-brand" />}
            title={t('filters.noMatches')}
          />
        ) : (
          <EmptyState
            icon={<Calendar className="w-6 h-6 text-brand" />}
            title={t(`gym.coachBookings.empty.${statusTab}`)}
            description={t('gym.coachBookings.emptyHint')}
          />
        )
      ) : (
        <div className="space-y-3">
          {filtered.map(b => (
            <Card key={b.id}>
              <div className="flex justify-between items-start mb-1">
                <p className="font-semibold text-ink-900">
                  {fmt.date(b.scheduledStart, {
                    weekday: 'short', month: 'short', day: 'numeric',
                  })}
                </p>
                <StatusBadge status={b.status} />
              </div>
              <p className="text-sm text-ink-500">
                {fmt.time(b.scheduledStart, {
                  hour: '2-digit', minute: '2-digit',
                })}
                {/* No mode label — every row here is in person by definition. */}
                {' · In Person · '}
                {formatEGP(b.price)}
              </p>
              <p className="text-sm text-ink-700 mt-1">{b.clientFullName}</p>
              {b.paymentConfirmationStatus === 'PENDING' && (
                <p className="text-xs text-amber-700 mt-1">{t('cash.notConfirmedYet')}</p>
              )}
            </Card>
          ))}
        </div>
      )}
    </div>
  )
}
