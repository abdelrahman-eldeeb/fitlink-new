import { useEffect, useState } from 'react'
import { Hand } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { packagesApi } from '../../api/packages'
import { workoutsApi } from '../../api/workouts'
import { invitationsApi } from '../../api/invitations'
import type { InvitationResponse } from '../../api/invitations'
import type { CoachEarningsResponse, ReportPeriod } from '../../types'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton, SkeletonStats } from '../../components/Skeleton'
import {
  BriefcaseIcon,
  DocumentIcon,
  CalendarIcon,
  ChevronRightIcon
} from '../../components/Icons'
import type { BookingResponse, CoachProfileResponse, PackageCancellationDecisionResponse } from '../../types'

export function CoachHome() {
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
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

  const invitationsSection = useSection(
    () => (profileId ? invitationsApi.listForCoach(profileId) : null),
    [profileId], [] as InvitationResponse[], 'Could not load invitations.',
  )
  const earningsSection = useSection(
    () => (profileId ? coachesApi.getEarnings(profileId, period) : null),
    [profileId, period], null as CoachEarningsResponse | null, 'Could not load revenue.',
  )

  /* Sessions that still need a plan written. There is no "request a plan"
     action anywhere in the product, so this is derived rather than counted:
     an upcoming confirmed session with no plan attached is work the coach owes.
     Fetched per booking because plans have no bulk endpoint. */
  const plansSection = useSection(
    () => {
      const soon = bookings.filter(b =>
        b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date())
      if (soon.length === 0) return Promise.resolve([] as BookingResponse[])
      return Promise.all(soon.map(b =>
        workoutsApi.getPlanForBooking(b.id).then(() => null).catch(() => b)))
        .then(rows => rows.filter((b): b is BookingResponse => b !== null))
    },
    [bookings], [] as BookingResponse[], 'Could not check workout plans.',
  )

  const today = new Date().toDateString()
  const sessionsToday = bookings.filter(b =>
    b.status === 'CONFIRMED' && new Date(b.scheduledStart).toDateString() === today)
  const newInvitations = invitationsSection.data.filter(i => i.status === 'PENDING')
  const plansOwed = plansSection.data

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

      {/* Today's Overview — what needs the coach's attention right now, each
          line a link to the place it gets dealt with. Rows with a count of zero
          are dropped rather than shown as "0", so the list is a to-do rather
          than a scoreboard. */}
      <div className="px-5 mt-5">
        <p className="font-bold text-ink-900 mb-3">Today's Overview</p>
        <Card className="divide-y divide-ink-100 !p-0">
          <OverviewRow
            to="/coach/bookings"
            count={sessionsToday.length}
            singular="session today"
            plural="sessions today"
            icon={<CalendarIcon active size={20} />}
            loading={bookingsSection.loading}
            emptyLabel="No sessions today"
          />
          <OverviewRow
            to="/coach/bookings"
            count={plansOwed.length}
            singular="workout plan to write"
            plural="workout plans to write"
            icon={<DocumentIcon active size={20} />}
            loading={plansSection.loading}
          />
          <OverviewRow
            to="/coach/hiring?tab=invites"
            count={newInvitations.length}
            singular="new invitation"
            plural="new invitations"
            icon={<BriefcaseIcon active size={20} />}
            loading={invitationsSection.loading}
          />
        </Card>
      </div>

      {/* Revenue */}
      <div className="px-5 mt-6">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">Revenue</p>
          <div className="flex gap-1">
            {(['DAY', 'WEEK', 'MONTH'] as ReportPeriod[]).map(p => (
              <button key={p} onClick={() => setPeriod(p)}
                className={`px-2.5 h-8 rounded-pill text-xs font-medium border ${
                  period === p ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-600'
                }`}>
                {p === 'DAY' ? 'Day' : p === 'WEEK' ? 'Week' : 'Month'}
              </button>
            ))}
          </div>
        </div>
        <SectionBody section={earningsSection} skeleton={<SkeletonStats tiles={2} />}>
          {earningsSection.data && (
            <Link to="/coach/earnings" className="block">
              <Card className="!bg-teal-600 text-white">
                <p className="text-xs font-semibold uppercase opacity-80">
                  {period === 'DAY' ? 'Today' : period === 'WEEK' ? 'This week' : 'This month'}
                </p>
                <p className="text-3xl font-bold mt-1">
                  EGP {Number(earningsSection.data.totalEarnings).toFixed(2)}
                </p>
                <p className="text-xs opacity-80 mt-1">
                  {earningsSection.data.sessionCount} session{earningsSection.data.sessionCount !== 1 ? 's' : ''}
                  {' · '}
                  {earningsSection.data.packageCount} package{earningsSection.data.packageCount !== 1 ? 's' : ''}
                  {' · see full breakdown →'}
                </p>
              </Card>
            </Link>
          )}
        </SectionBody>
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

/**
 * One line of Today's Overview. Renders nothing at all when the count is zero —
 * the panel is a list of what needs doing, and "0 invitations" is not a task.
 * The exception is sessions, where "no sessions today" is genuinely useful.
 */
function OverviewRow({
  to, count, singular, plural, icon, loading, emptyLabel,
}: {
  to: string
  count: number
  singular: string
  plural: string
  icon: React.ReactNode
  loading: boolean
  emptyLabel?: string
}) {
  if (loading) {
    return (
      <div className="flex items-center gap-3 px-4 py-3.5">
        <Skeleton className="w-9 h-9 rounded-2xl" />
        <Skeleton className="h-3.5 w-40 rounded-full" />
      </div>
    )
  }
  if (count === 0 && !emptyLabel) return null

  return (
    <Link to={to} className="flex items-center gap-3 px-4 py-3.5 active:bg-ink-100/60 transition-colors">
      <div className="w-9 h-9 rounded-2xl bg-teal-50 flex items-center justify-center flex-shrink-0">
        {icon}
      </div>
      <p className="flex-1 text-sm text-ink-900">
        {count === 0 ? emptyLabel : (
          <>
            <span className="font-bold">{count}</span>{' '}
            {count === 1 ? singular : plural}
          </>
        )}
      </p>
      {count > 0 && <ChevronRightIcon />}
    </Link>
  )
}
