import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import type { BookingResponse } from '../../types'

function formatEGP(price: number | string): string {
  return `EGP ${parseFloat(String(price)).toFixed(2)}`
}

function isPast(str: string)   { return new Date(str) < new Date() }
function isFuture(str: string) { return new Date(str) > new Date() }

type StatusTab = 'upcoming' | 'pending' | 'completed'

export function CoachMyBookings() {
  const { profileId } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')

  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForCoach(profileId).then(setBookings).finally(() => setLoading(false))
  }, [profileId])

  const filtered = bookings.filter(b => {
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && isFuture(b.scheduledStart)
    } else if (statusTab === 'pending') {
      // Ongoing (started but not ended) or past-but-unfinalized
      return b.status === 'CONFIRMED' && isPast(b.scheduledStart)
    } else {
      return b.status === 'COMPLETED' || b.status === 'CANCELLED'
    }
  })

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5 pb-6">

        {/* Status toggle: Upcoming | Pending | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-9 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-teal-600 text-white border-teal-600'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {s === 'upcoming' ? 'Upcoming' : s === 'pending' ? 'Pending' : 'Completed'}
            </button>
          ))}
        </div>

        {loading ? (
          <Spinner />
        ) : filtered.length === 0 ? (
          <EmptyState
            icon="📅"
            title={statusTab === 'upcoming' ? 'No upcoming sessions' : statusTab === 'pending' ? 'No pending sessions' : 'No completed sessions'}
          />
        ) : (
          <div className="space-y-3">
            {filtered.map((b) => (
              <Card key={b.id}>
                <div className="flex justify-between items-start mb-1">
                  <p className="font-semibold text-ink-900">
                    {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                  </p>
                  <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                </div>
                <p className="text-sm text-ink-500">
                  {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                    hour: '2-digit', minute: '2-digit',
                  })}
                  {' · '}
                  {b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                  {' · '}
                  {formatEGP(b.price)}
                </p>
                {b.status === 'CONFIRMED' && isFuture(b.scheduledEnd) && (
                  <Link
                    to={`/coach/clients/${b.clientProfileId}/plan`}
                    className="text-xs text-teal-700 font-semibold mt-2 inline-block"
                  >
                    Manage workout plan →
                  </Link>
                )}
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
