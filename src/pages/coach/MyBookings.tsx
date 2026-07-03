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

export function CoachMyBookings() {
  const { profileId } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForCoach(profileId).then(setBookings).finally(() => setLoading(false))
  }, [profileId])

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5">
        {loading ? (
          <Spinner />
        ) : bookings.length === 0 ? (
          <EmptyState icon="📅" title="No bookings yet" />
        ) : (
          <div className="space-y-3">
            {bookings.map((b) => (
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
                <Link
                  to={`/coach/clients/${b.clientProfileId}/plan`}
                  className="text-xs text-teal-700 font-semibold mt-2 inline-block"
                >
                  Manage workout plan →
                </Link>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
