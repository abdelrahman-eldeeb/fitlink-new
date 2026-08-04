import { useEffect, useState } from 'react'
import { Hand, ClipboardList, UserSearch, Wallet, CalendarDays } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { packagesApi } from '../../api/packages'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { SectionBody } from '../../components/SectionBody'
import {
  ClockIcon,
  BriefcaseIcon,
  DocumentIcon,
  CalendarIcon,
  EnvelopeIcon,
  ProfileIcon,
  UsersIcon,
} from '../../components/Icons'
import type { BookingResponse, CoachProfileResponse, PackageCancellationDecisionResponse } from '../../types'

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
  const [pendingCancellations, setPendingCancellations] = useState<PackageCancellationDecisionResponse[]>([])
  const [decidingId, setDecidingId] = useState<number | null>(null)

  function loadPendingCancellations() {
    if (!profileId) return
    packagesApi.listPendingCancellations(profileId).then(setPendingCancellations).catch(() => {})
  }

  /* The approval banner and the schedule came from two endpoints behind one
     Promise.all, so a coach awaiting approval couldn't see that until their
     booking list had loaded too. */
  const profileSection = useSection(
    () => (profileId ? coachesApi.getById(profileId) : null),
    [profileId], null as CoachProfileResponse | null, 'Could not load your profile.',
  )
  const bookingsSection = useSection(
    () => (profileId ? bookingsApi.listForCoach(profileId) : null),
    [profileId], [] as BookingResponse[], 'Could not load your schedule.',
  )
  const profile = profileSection.data
  const bookings = bookingsSection.data

  useEffect(() => { loadPendingCancellations() }, [profileId])

  async function handleDecision(decisionId: number, decision: 'RETURN' | 'CONSUME') {
    setDecidingId(decisionId)
    try {
      await packagesApi.decideCancellation(decisionId, decision)
      loadPendingCancellations()
    } finally {
      setDecidingId(null)
    }
  }


  const upcoming = bookings.filter((b) => b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date())

  return (
    <div className="pb-4">
      <div className="px-5 pt-6 pb-2">
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">Welcome back, {user?.fullName.split(' ')[0]} <Hand className="w-4 h-4 text-teal-600" /></p>
        <h1 className="text-xl font-bold text-ink-900">Coach Dashboard</h1>
      </div>

      {!profileSection.loading && profile?.approvalStatus !== 'APPROVED' && (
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
          {/* US-57d — only gym-affiliated coaches can be assigned to classes. */}
          {profile?.affiliatedGymId != null && (
            <QuickAction to="/coach/classes" label="My Classes">
              <CalendarDays className="w-[22px] h-[22px] text-teal-600" />
            </QuickAction>
          )}
          <QuickAction to="/coach/clients" label="My Clients">
            <UsersIcon active size={22} />
          </QuickAction>
          <QuickAction to="/coach/browse-clients" label="Browse Clients">
            <UserSearch className="w-[22px] h-[22px] text-teal-600" />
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
          <QuickAction to="/coach/packages" label="Packages">
            <ClipboardList className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/coach/earnings" label="Earnings">
            <Wallet className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/coach/profile" label="My Profile">
            <ProfileIcon active size={22} />
          </QuickAction>
        </div>
      </div>

      {/* US-16b — pending package cancellation decisions */}
      {pendingCancellations.length > 0 && (
        <div className="px-5 mt-6">
          <p className="font-bold text-ink-900 mb-3">Package Cancellations Awaiting You</p>
          <div className="space-y-2">
            {pendingCancellations.map(d => (
              <Card key={d.id} className="border-amber-200 bg-amber-50">
                <p className="text-sm font-semibold text-amber-700">{d.clientName}</p>
                <p className="text-xs text-amber-700 mt-0.5">
                  Cancelled a package session within 2 hours of the start time. Return the
                  credit, or let it be consumed?
                </p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'RETURN')}>
                    Return credit
                  </Button>
                  <Button variant="outline" className="flex-1 h-11 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'CONSUME')}>
                    Consume credit
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        </div>
      )}

      {/* Next Up */}
      <div className="px-5 mt-6">
        <p className="font-bold text-ink-900 mb-3">Next Up</p>
        <SectionBody section={bookingsSection} rows={2}>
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
        </SectionBody>
      </div>
    </div>
  )
}
