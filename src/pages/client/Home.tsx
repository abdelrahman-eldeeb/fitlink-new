import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import type { BookingResponse, CoachProfileResponse } from '../../types'

export function ClientHome() {
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming] = useState<BookingResponse | null>(null)
  const [coachName, setCoachName] = useState<string>('')
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    bookingsApi
      .listForClient(profileId)
      .then(async (bookings) => {
        const next = bookings.find((b) => b.status === 'CONFIRMED') ?? null
        setUpcoming(next)
        if (next) {
          const coach = await coachesApi.getById(next.coachProfileId)
          setCoachName(coach.fullName)
        }
      })
      .finally(() => setLoading(false))
  }, [profileId])

  return (
    <div className="px-5 pt-6">
      <p className="text-sm text-ink-500">Good morning, {user?.fullName.split(' ')[0]} 👋</p>
      <h1 className="text-xl font-bold text-ink-900">Ready to crush your goals today?</h1>

      <div className="mt-5">
        {loading ? (
          <Spinner />
        ) : upcoming ? (
          <Card>
            <p className="text-xs font-semibold text-teal-700 uppercase">Upcoming Session</p>
            <p className="font-bold text-ink-900 mt-1">
              {new Date(upcoming.scheduledStart).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
              {' · '}
              {new Date(upcoming.scheduledStart).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}
            </p>
            <p className="text-sm text-ink-500">with {coachName || 'your coach'}</p>
            <Link to={`/client/bookings`} className="text-teal-700 text-sm font-semibold mt-2 inline-block">
              View details →
            </Link>
          </Card>
        ) : (
          <Card>
            <EmptyState icon="📅" title="No upcoming sessions" description="Book a session with a coach to get started." />
          </Card>
        )}
      </div>

      <p className="font-semibold text-ink-900 mt-6 mb-3">Quick Actions</p>
      <div className="grid grid-cols-4 gap-3">
        <QuickAction to="/client/explore" icon="🔍" label="Find Coaches" />
        <QuickAction to="/client/explore" icon="📅" label="Book Session" />
        <QuickAction to="/client/bookings" icon="🗓️" label="My Schedule" />
        <QuickAction to="/client/health" icon="📈" label="My Progress" />
      </div>
    </div>
  )
}

function QuickAction({ to, icon, label }: { to: string; icon: string; label: string }) {
  return (
    <Link to={to} className="flex flex-col items-center gap-1.5 p-3 rounded-card border border-ink-100 text-center">
      <span className="text-xl">{icon}</span>
      <span className="text-[11px] font-medium text-ink-700 leading-tight">{label}</span>
    </Link>
  )
}
