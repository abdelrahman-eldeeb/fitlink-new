import { useEffect, useState } from 'react'
import { Hand } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import {
  ClockIcon,
  BriefcaseIcon,
  DocumentIcon,
  CalendarIcon,
  EnvelopeIcon,
  ProfileIcon,
} from '../../components/Icons'
import type { BookingResponse, CoachProfileResponse } from '../../types'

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

export function CoachHome() {
  const { user, profileId } = useAuth()
  const [profile, setProfile] = useState<CoachProfileResponse | null>(null)
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    Promise.all([coachesApi.getById(profileId), bookingsApi.listForCoach(profileId)])
      .then(([p, b]) => { setProfile(p); setBookings(b) })
      .finally(() => setLoading(false))
  }, [profileId])

  if (loading) return <Spinner />

  const upcoming = bookings.filter((b) => b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date())

  return (
    <div className="pb-4">
      <div className="px-5 pt-6 pb-2">
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">Welcome back, {user?.fullName.split(' ')[0]} <Hand className="w-4 h-4 text-teal-600" /></p>
        <h1 className="text-xl font-bold text-ink-900">Coach Dashboard</h1>
      </div>

      {profile?.approvalStatus !== 'APPROVED' && (
        <div className="px-5 mt-2">
          <Card className="border-amber-200 bg-amber-50">
            <p className="text-sm font-semibold text-amber-700">
              {profile?.approvalStatus === 'PENDING' ? 'Awaiting admin approval' : 'Application rejected'}
            </p>
            <p className="text-xs text-amber-700 mt-1">
              You can't accept bookings until an admin approves your account.
            </p>
          </Card>
        </div>
      )}

      {/* Stats */}
      <div className="px-5 grid grid-cols-2 gap-3 mt-5">
        <Card>
          <p className="text-2xl font-bold text-ink-900">{upcoming.length}</p>
          <p className="text-xs text-ink-500">Upcoming Sessions</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-ink-900">{profile?.specialtyNames.length ?? 0}</p>
          <p className="text-xs text-ink-500">Specialties Listed</p>
        </Card>
      </div>

      {/* Quick Actions */}
      <div className="px-5 mt-6">
        <p className="font-bold text-ink-900 mb-3">Quick Actions</p>
        <div className="grid grid-cols-3 gap-3">
          <QuickAction to="/coach/availability" label="Add Slots">
            <ClockIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/bookings" label="My Bookings">
            <CalendarIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/jobs" label="Find Gym Jobs">
            <BriefcaseIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/invitations" label="Invitations">
            <EnvelopeIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/templates" label="Templates">
            <DocumentIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/profile" label="My Profile">
            <ProfileIcon active size={22} />
          </QuickAction>
        </div>
      </div>

      {/* Next Up */}
      <div className="px-5 mt-6">
        <p className="font-bold text-ink-900 mb-3">Next Up</p>
        {upcoming.length === 0 ? (
          <p className="text-sm text-ink-500">No upcoming sessions.</p>
        ) : (
          <div className="space-y-2">
            {upcoming.slice(0, 3).map((b) => (
              <Card key={b.id} className="flex justify-between items-center">
                <div>
                  <p className="text-sm font-medium text-ink-900">
                    {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                  </p>
                  <p className="text-xs text-ink-500">
                    {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                      hour: '2-digit', minute: '2-digit',
                    })}
                  </p>
                </div>
                <Badge tone={statusTone(b.status)}>{b.status}</Badge>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
