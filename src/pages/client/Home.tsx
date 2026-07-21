import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { BellIcon, ExploreIcon, BuildingIcon, CalendarIcon, ChartIcon, ClockIcon } from '../../components/Icons'
import { FLLogo } from '../../components/Logo'
import { usePostSessionPrompt } from '../../hooks/usePostSessionPrompt'
import type { BookingResponse, CoachProfileResponse } from '../../types'

const DONE_KEY = 'fitlink_session_done'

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
  const [allBookings, setAllBookings] = useState<BookingResponse[]>([])
  const [upcoming, setUpcoming]   = useState<BookingResponse[]>([])
  const [coaches, setCoaches]     = useState<Record<number, CoachProfileResponse>>({})
  const [loading, setLoading]     = useState(true)

  function load() {
    if (!profileId) return
    bookingsApi.listForClient(profileId)
      .then(async (bookings) => {
        setAllBookings(bookings)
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
  }

  useEffect(load, [profileId])

  const {
    promptBooking, setPromptBooking,
    disputeBookingId, setDisputeBookingId,
    busyId, toast,
    handleComplete, handleRaiseDispute,
  } = usePostSessionPrompt(allBookings, DONE_KEY, load)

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

      {toast && (
        <div className="mx-5 mt-2 bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
          {toast}
        </div>
      )}

      {/* Greeting */}
      <div className="px-5 mt-3 mb-5">
        <p className="text-sm text-ink-500">Hey, {firstName} 👋</p>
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

      {/* Post-session popup */}
      {promptBooking && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How did your session go?</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {new Date(promptBooking.scheduledStart).toLocaleDateString(undefined, {
                weekday: 'long', month: 'short', day: 'numeric',
              })}
            </p>
            <div className="space-y-3">
              <Button fullWidth disabled={busyId === `complete-${promptBooking.id}`}
                onClick={() => handleComplete(promptBooking.id)}>
                {busyId === `complete-${promptBooking.id}` ? 'Saving…' : '✓ Mark as completed'}
              </Button>
              <Button fullWidth variant="outline" onClick={() => {
                setPromptBooking(null); setDisputeBookingId(promptBooking.id)
              }}>
                Report an issue
              </Button>
              <button className="w-full text-xs text-ink-500 py-2"
                onClick={() => setPromptBooking(null)}>
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
