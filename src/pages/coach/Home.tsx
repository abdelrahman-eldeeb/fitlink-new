import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import type { BookingResponse, CoachProfileResponse } from '../../types'

export function CoachHome() {
  const { user, profileId } = useAuth()
  const [profile, setProfile] = useState<CoachProfileResponse | null>(null)
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    Promise.all([coachesApi.getById(profileId), bookingsApi.listForCoach(profileId)])
      .then(([p, b]) => {
        setProfile(p)
        setBookings(b)
      })
      .finally(() => setLoading(false))
  }, [profileId])

  if (loading) return <Spinner />

  const upcoming = bookings.filter((b) => b.status === 'CONFIRMED')

  return (
    <div className="px-5 pt-6">
      <p className="text-sm text-ink-500">Welcome back, {user?.fullName.split(' ')[0]} 👋</p>
      <h1 className="text-xl font-bold text-ink-900">Coach Dashboard</h1>

      {profile?.approvalStatus !== 'APPROVED' && (
        <Card className="mt-4 border-amber-200 bg-amber-50">
          <p className="text-sm font-semibold text-amber-700">
            {profile?.approvalStatus === 'PENDING' ? 'Awaiting admin approval' : 'Application rejected'}
          </p>
          <p className="text-xs text-amber-700 mt-1">
            You can't accept bookings until an admin approves your account.
          </p>
        </Card>
      )}

      <div className="grid grid-cols-2 gap-3 mt-5">
        <Card>
          <p className="text-2xl font-bold text-ink-900">{upcoming.length}</p>
          <p className="text-xs text-ink-500">Upcoming Sessions</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-ink-900">{profile?.specialtyNames.length ?? 0}</p>
          <p className="text-xs text-ink-500">Specialties Listed</p>
        </Card>
      </div>

      <p className="font-semibold text-ink-900 mt-6 mb-3">Quick Actions</p>
      <div className="grid grid-cols-3 gap-3">
        <Link to="/coach/availability" className="flex flex-col items-center gap-1.5 p-3 rounded-card border border-ink-100 text-center">
          <span className="text-xl">🗓️</span>
          <span className="text-[11px] font-medium text-ink-700">Add Slots</span>
        </Link>
        <Link to="/coach/jobs" className="flex flex-col items-center gap-1.5 p-3 rounded-card border border-ink-100 text-center">
          <span className="text-xl">🏋️</span>
          <span className="text-[11px] font-medium text-ink-700">Find Gym Jobs</span>
        </Link>
        <Link to="/coach/templates" className="flex flex-col items-center gap-1.5 p-3 rounded-card border border-ink-100 text-center">
          <span className="text-xl">📋</span>
          <span className="text-[11px] font-medium text-ink-700">Templates</span>
        </Link>
      </div>

      <p className="font-semibold text-ink-900 mt-6 mb-3">Next Up</p>
      {upcoming.length === 0 ? (
        <p className="text-sm text-ink-500">No upcoming sessions.</p>
      ) : (
        <div className="space-y-2">
          {upcoming.slice(0, 3).map((b) => (
            <Card key={b.id} className="flex justify-between items-center">
              <div>
                <p className="text-sm font-medium text-ink-900">
                  {new Date(b.scheduledStart).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
                </p>
                <p className="text-xs text-ink-500">
                  {new Date(b.scheduledStart).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}
                </p>
              </div>
              <Badge tone={statusTone(b.status)}>{b.status}</Badge>
            </Card>
          ))}
        </div>
      )}
    </div>
  )
}
