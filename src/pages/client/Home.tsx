import { useEffect, useState } from 'react'
import { Hand, Hourglass } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { Mail } from 'lucide-react'
import { BellIcon, ExploreIcon, BuildingIcon, CalendarIcon, ChartIcon, ClockIcon } from '../../components/Icons'
import { FLLogo } from '../../components/Logo'
import type { BookingResponse, CoachProfileResponse } from '../../types'

function QuickAction({ to, label, children }: {
  to: string; label: string; children: React.ReactNode
}) {
  return (
    <Link to={to}
      className="flex flex-col items-center gap-2 p-3 rounded-card bg-white shadow-card
                 hover:shadow-card-md transition-shadow">
      <div className="w-10 h-10 rounded-2xl bg-teal-50 flex items-center justify-center">
        {children}
      </div>
      <span className="text-[10px] font-medium text-ink-700 text-center leading-tight">{label}</span>
    </Link>
  )
}

export function ClientHome() {
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming]   = useState<BookingResponse[]>([])
  const [coaches, setCoaches]     = useState<Record<number, CoachProfileResponse>>({})
  const [loading, setLoading]     = useState(true)

  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForClient(profileId)
      .then(async (bookings) => {
        const upcomingSessions = bookings.filter(
          b => b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date()
        )
        setUpcoming(upcomingSessions)

        // Fetch coach names for the upcoming sessions
        const coachIds = [...new Set(upcomingSessions.map(b => b.coachProfileId))]
        const fetched: Record<number, CoachProfileResponse> = {}
        await Promise.all(
          coachIds.map(id =>
            coachesApi.getById(id).then(c => { fetched[id] = c }).catch(() => {})
          )
        )
        setCoaches(fetched)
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
        </button>
      </div>

      {/* Greeting */}
      <div className="px-5 mt-3 mb-5">
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">Hey, {firstName} <Hand className="w-4 h-4 text-teal-600" /></p>
        <h1 className="text-xl font-bold text-ink-900">Ready to crush your goals today?</h1>
      </div>

      {/* Quick Actions */}
      <div className="px-5 mb-6">
        <p className="font-bold text-ink-900 mb-3">Quick Actions</p>
        <div className="grid grid-cols-4 gap-3">
          <QuickAction to="/client/explore?tab=coaches" label="Find Trainers">
            <ExploreIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/explore?tab=gyms" label="Find Gyms">
            <BuildingIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/bookings" label="My Schedule">
            <ClockIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/health" label="My Progress">
            <ChartIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/inquiries" label="Inquiries">
            <Mail className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/client/waitlist" label="Waitlist">
            <Hourglass className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
        </div>
      </div>

      {/* Upcoming sessions — shown directly on home so tapping My Schedule
          shows them immediately rather than requiring the user to navigate away */}
      <div className="px-5">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">My Schedule</p>
          <Link to="/client/bookings"
            className="text-xs font-semibold text-teal-600">
            See all →
          </Link>
        </div>

        {loading ? <Spinner /> : upcoming.length === 0 ? (
          <EmptyState
            icon={<CalendarIcon active size={28} />}
            title="No upcoming sessions"
            description="Find a coach to book your first session." />
        ) : (
          <div className="space-y-2">
            {upcoming.slice(0, 3).map(b => {
              const coach = coaches[b.coachProfileId]
              return (
                <Card key={b.id} className="flex justify-between items-start">
                  <div>
                    <p className="font-semibold text-ink-900 text-sm">
                      {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    <p className="text-xs text-ink-500">
                      {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {coach ? ` · with ${coach.fullName}` : ''}
                      {' · '}{b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                    </p>
                  </div>
                  <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                </Card>
              )
            })}
            {upcoming.length > 3 && (
              <Link to="/client/bookings"
                className="text-xs text-center text-teal-600 font-semibold block pt-1">
                +{upcoming.length - 3} more sessions →
              </Link>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
