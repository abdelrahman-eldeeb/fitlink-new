import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { BellIcon, ExploreIcon, CalendarIcon, ChartIcon, ClockIcon } from '../../components/Icons'
import { FLLogo } from '../../components/Logo'
import type { BookingResponse, CoachProfileResponse } from '../../types'

export function ClientHome() {
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming] = useState<BookingResponse | null>(null)
  const [coach, setCoach] = useState<CoachProfileResponse | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    bookingsApi
      .listForClient(profileId)
      .then(async (bookings) => {
        const next = bookings.find((b) => b.status === 'CONFIRMED') ?? null
        setUpcoming(next)
        if (next) {
          const c = await coachesApi.getById(next.coachProfileId)
          setCoach(c)
        }
      })
      .finally(() => setLoading(false))
  }, [profileId])

  const firstName = user?.fullName.split(' ')[0] ?? 'there'

  return (
    <div className="pb-4">
      {/* Top bar */}
      <div className="flex items-center justify-between px-5 pt-6 pb-2">
        <FLLogo size={32} />
        <button className="relative w-10 h-10 rounded-full bg-ink-100 flex items-center justify-center">
          <BellIcon size={20} />
          <span className="absolute top-1.5 right-1.5 w-2 h-2 rounded-full bg-teal-500" />
        </button>
      </div>

      {/* Greeting */}
      <div className="px-5 mt-3 mb-5">
        <p className="text-sm text-ink-500">Good morning, {firstName} 👋</p>
        <h1 className="text-xl font-bold text-ink-900">Ready to crush your goals today?</h1>
      </div>

      {/* Upcoming session card */}
      <div className="px-5 mb-6">
        {loading ? (
          <Spinner />
        ) : upcoming ? (
          <Card className="bg-gradient-to-r from-teal-600 to-teal-500 text-white border-0 shadow-card-md">
            <p className="text-xs font-semibold uppercase tracking-wider text-teal-100 mb-1">
              Upcoming Session
            </p>
            <p className="font-bold text-lg leading-tight">
              {new Date(upcoming.scheduledStart).toLocaleDateString(undefined, {
                weekday: 'long',
                month: 'short',
                day: 'numeric',
              })}
            </p>
            <p className="text-teal-100 text-sm mt-0.5">
              {new Date(upcoming.scheduledStart).toLocaleTimeString(undefined, {
                hour: '2-digit',
                minute: '2-digit',
              })}
              {coach ? ` · with ${coach.fullName}` : ''}
            </p>
            <div className="mt-3 flex items-center justify-between">
              <span className="text-xs bg-white/20 rounded-pill px-3 py-1 font-medium">
                {upcoming.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
              </span>
              <Link
                to="/client/bookings"
                className="text-xs font-semibold text-white underline underline-offset-2"
              >
                View details →
              </Link>
            </div>
          </Card>
        ) : (
          <Card className="bg-gradient-to-r from-teal-600 to-teal-500 text-white border-0">
            <p className="text-sm font-medium text-teal-100">No upcoming sessions</p>
            <Link to="/client/explore" className="text-sm font-semibold text-white underline mt-1 inline-block">
              Find a coach →
            </Link>
          </Card>
        )}
      </div>

      {/* Quick Actions */}
      <div className="px-5 mb-6">
        <p className="font-bold text-ink-900 mb-3">Quick Actions</p>
        <div className="grid grid-cols-4 gap-3">
          <QuickAction to="/client/explore" label="Find Trainers">
            <ExploreIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/explore" label="Book Session">
            <CalendarIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/bookings" label="My Schedule">
            <ClockIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/health" label="My Progress">
            <ChartIcon active size={22} />
          </QuickAction>
        </div>
      </div>

      {/* Recommended section placeholder */}
      <div className="px-5">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">Recommended for you</p>
          <Link to="/client/explore" className="text-xs font-semibold text-teal-600">See all</Link>
        </div>
        <Link to="/client/explore">
          <Card className="flex items-center gap-3">
            <div className="w-12 h-12 rounded-2xl bg-teal-50 flex items-center justify-center">
              <ExploreIcon active size={22} />
            </div>
            <div>
              <p className="font-semibold text-ink-900 text-sm">Browse all coaches</p>
              <p className="text-xs text-ink-500">Certified coaches in Alexandria</p>
            </div>
          </Card>
        </Link>
      </div>
    </div>
  )
}

function QuickAction({
  to,
  label,
  children,
}: {
  to: string
  label: string
  children: React.ReactNode
}) {
  return (
    <Link
      to={to}
      className="flex flex-col items-center gap-2 p-3 rounded-card bg-white shadow-card hover:shadow-card-md transition-shadow"
    >
      <div className="w-10 h-10 rounded-2xl bg-teal-50 flex items-center justify-center">
        {children}
      </div>
      <span className="text-[10px] font-medium text-ink-700 text-center leading-tight">{label}</span>
    </Link>
  )
}
