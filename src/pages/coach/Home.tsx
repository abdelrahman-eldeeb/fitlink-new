import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { Hand, ScanLine } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Trans, useTranslation } from 'react-i18next'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { HomeBanners } from '../../components/HomeBanners'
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
import { Badge, StatusBadge } from '../../components/Badge'
import { SectionBody } from '../../components/SectionBody'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { Skeleton, SkeletonStats } from '../../components/Skeleton'
import {
  BriefcaseIcon,
  DocumentIcon,
  CalendarIcon,
  ChevronRightIcon
} from '../../components/Icons'
import { schedulesApi } from '../../api/schedules'
import type {
  BookingResponse, ClassScheduleResponse, CoachProfileResponse,
  PackageCancellationDecisionResponse,
} from '../../types'

export function CoachHome() {
  const { t } = useTranslation()
  const fmt = useFormat()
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
    [profileId], null as CoachProfileResponse | null, t('coach.home.profileFailed'),
  )
  const bookingsSection = useSection(
    () => (profileId ? bookingsApi.listForCoach(profileId) : null),
    [profileId], [] as BookingResponse[], t('coach.home.scheduleFailed'),
  )
  const profile = profileSection.data
  const bookings = bookingsSection.data

  const invitationsSection = useSection(
    () => (profileId ? invitationsApi.listForCoach(profileId) : null),
    [profileId], [] as InvitationResponse[], t('coach.home.invitationsFailed'),
  )
  const classesSection = useSection(
    () => (profileId ? schedulesApi.listForCoach(profileId) : null),
    [profileId], [] as ClassScheduleResponse[], t('coach.myClasses.loadFailed'),
  )
  const classes = classesSection.data
  const earningsSection = useSection(
    () => (profileId ? coachesApi.getEarnings(profileId, period) : null),
    [profileId, period], null as CoachEarningsResponse | null, t('coach.home.revenueFailed'),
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
    [bookings], [] as BookingResponse[], t('coach.home.plansFailed'),
  )

  const today = new Date().toDateString()
  const sessionsToday = bookings.filter(b =>
    b.status === 'CONFIRMED' && new Date(b.scheduledStart).toDateString() === today)
  /* A deactivated class is off, and one the coach declined is unassigned
     server-side and never comes back in this list — so what's left is what
     they are actually expected to show up for. */
  const classesToday = classes.filter(c =>
    c.isActive !== false && new Date(`${c.classDate}T${c.startTime}`).toDateString() === today)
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

  /**
   * Next Up, sessions and classes together, in the order they actually happen.
   *
   * A gym-affiliated coach's day is both, so a list of only sessions answers
   * "what's next" wrongly whenever the answer is a class. Independent coaches
   * are never assigned any, so this needs no affiliation check — listForCoach
   * simply returns nothing for them and the list stays sessions-only.
   */
  const upcomingClasses = classes.filter(c =>
    c.isActive !== false && new Date(`${c.classDate}T${c.startTime}`) > new Date())

  const nextUp = [
    ...upcoming.map(b => ({
      kind: 'session' as const, at: new Date(b.scheduledStart), booking: b,
    })),
    ...upcomingClasses.map(c => ({
      kind: 'class' as const, at: new Date(`${c.classDate}T${c.startTime}`), cls: c,
    })),
  ].sort((a, b) => a.at.getTime() - b.at.getTime())

  return (
    <div className="pb-4">
      {/* Same top bar the client's Home has. The inbox is keyed by user id, not
          role, so a coach's assignments, disputes and credit changes were
          already landing in it — there was just nowhere to read them. */}
      <div className="flex items-center justify-between px-5 pt-6 pb-2">
        <FLLogo size={32} />
        <NotificationBell />
      </div>

      <div className="px-5 mt-3 pb-2">
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">{t('coach.home.welcomeBack', { name: user?.fullName.split(' ')[0] })} <Hand className="w-4 h-4 text-brand" /></p>
        <h1 className="text-xl font-bold text-ink-900">{t('coach.home.title')}</h1>
      </div>

      {!profileSection.loading && profile?.approvalStatus !== 'APPROVED' && (
        <div className="px-5 mt-2">
          <Card className="border-amber-200 bg-amber-50">
            <p className="text-sm font-semibold text-amber-700">
              {t(profile?.approvalStatus === 'PENDING' ? 'coach.home.awaitingApproval' : 'coach.home.applicationRejected')}
            </p>
            <p className="text-xs text-amber-700 mt-1">
              {t('coach.home.approvalHint')}
            </p>
          </Card>
        </div>
      )}

      {profile?.inPersonPaused && (
        <div className="px-5 mt-2">
          <InPersonPausedNotice profile={profile} />
        </div>
      )}

      {/* Admin-managed promotions (Admin → Banners), coach ones only. */}
      <HomeBanners className="mt-3" />

      {/* The desk's main job, one tap from Home. */}
      <div className="px-5 mt-3">
        <Link to="/coach/scan">
          <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
            <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
              <ScanLine className="w-5 h-5 text-brand" />
            </div>
            <div className="flex-1 min-w-0">
              <p className="font-semibold text-ink-900 text-sm">{t('scanner.homeTitle')}</p>
              <p className="text-xs text-ink-500">{t('scanner.homeHint')}</p>
            </div>
            <ChevronRightIcon />
          </Card>
        </Link>
      </div>

      {/* Today's Overview — what needs the coach's attention right now, each
          line a link to the place it gets dealt with. Rows with a count of zero
          are dropped rather than shown as "0", so the list is a to-do rather
          than a scoreboard. */}
      <div className="px-5 mt-5">
        <p className="font-bold text-ink-900 mb-3">{t('coach.home.todaysOverview')}</p>
        <Card className="divide-y divide-ink-100 !p-0">
          <OverviewRow
            to="/coach/bookings"
            count={sessionsToday.length}
            labelKey="coach.home.overview.sessionsToday"
            icon={<CalendarIcon active size={20} />}
            loading={bookingsSection.loading}
            emptyLabel={t('coach.home.overview.noSessionsToday')}
          />
          {/* Classes the gym put this coach on today. Sat only in My Classes
              before, so a coach whose day was a class rather than a session
              opened Home to "No sessions today" and nothing else — the one
              screen meant to say what today holds was the one screen that
              didn't know about classes. Independent coaches never have any,
              and a zero count drops the row anyway. */}
          <OverviewRow
            to="/coach/bookings?tab=classes"
            count={classesToday.length}
            labelKey="coach.home.overview.classesToday"
            icon={<CalendarIcon active size={20} />}
            loading={classesSection.loading}
          />
          <OverviewRow
            to="/coach/bookings"
            count={plansOwed.length}
            labelKey="coach.home.overview.plansToWrite"
            icon={<DocumentIcon active size={20} />}
            loading={plansSection.loading}
          />
          <OverviewRow
            to="/coach/hiring?tab=invites"
            count={newInvitations.length}
            labelKey="coach.home.overview.newInvitations"
            icon={<BriefcaseIcon active size={20} />}
            loading={invitationsSection.loading}
          />
        </Card>
      </div>

      {/* Revenue */}
      <div className="px-5 mt-6">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">{t('nav.revenue')}</p>
          <div className="flex gap-1">
            {(['DAY', 'WEEK', 'MONTH'] as ReportPeriod[]).map(p => (
              <button key={p} onClick={() => setPeriod(p)}
                className={`px-2.5 h-8 rounded-pill text-xs font-medium border ${
                  period === p ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
                }`}>
                {t(`period.${p}`)}
              </button>
            ))}
          </div>
        </div>
        <SectionBody section={earningsSection} skeleton={<SkeletonStats tiles={2} />}>
          {earningsSection.data && (
            <Link to="/coach/earnings" className="block">
              <Card className="!bg-brand-fill text-on-fill">
                <p className="text-xs font-semibold uppercase opacity-90">
                  {t(`period.label.${period}`)}
                </p>
                <p className="text-3xl font-bold mt-1">
                  {fmt.egp(Number(earningsSection.data.totalEarnings))}
                </p>
                <p className="text-xs opacity-90 mt-1">
                  {t('coach.home.sessionCount', { count: earningsSection.data.sessionCount })}
                  {' · '}
                  {t('coach.home.packageCount', { count: earningsSection.data.packageCount })}
                  {' · '}
                  {t('coach.home.seeBreakdown')}
                </p>
              </Card>
            </Link>
          )}
        </SectionBody>
      </div>

      {/* US-16b — pending package cancellation decisions */}
      {pendingCancellations.length > 0 && (
        <div className="px-5 mt-6">
          <p className="font-bold text-ink-900 mb-3">{t('coach.home.cancellationsTitle')}</p>
          <div className="space-y-2">
            {pendingCancellations.map(d => (
              <Card key={d.id} className="border-amber-200 bg-amber-50">
                <p className="text-sm font-semibold text-amber-700">{d.clientName}</p>
                <p className="text-xs text-amber-700 mt-0.5">
                  {t('coach.home.cancellationBody')}
                </p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'RETURN')}>
                    {t('coach.home.returnCredit')}
                  </Button>
                  <Button variant="outline" className="flex-1 h-11 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'CONSUME')}>
                    {t('coach.home.consumeCredit')}
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        </div>
      )}

      {/* Next Up */}
      <div className="px-5 mt-6">
        <p className="font-bold text-ink-900 mb-3">{t('coach.home.nextUp')}</p>
        <SectionBody section={bookingsSection} rows={2}>
        {nextUp.length === 0 ? (
          <p className="text-sm text-ink-500">{t('coach.home.nothingComing')}</p>
        ) : (
          <div className="space-y-2">
            {nextUp.slice(0, 3).map(item => {
              const when = `${fmt.date(item.at, {
                weekday: 'short', month: 'short', day: 'numeric',
              })} · ${fmt.time(item.at, {
                hour: '2-digit', minute: '2-digit',
              })}`

              /* Enough to walk into the room knowing what it is: who the
                 session is with and whether it's online, or which class at
                 which gym and how full it is. The old card showed a date, a
                 time and a status — none of which said what was happening. */
              if (item.kind === 'session') {
                const b = item.booking
                return (
                  <Link key={`s-${b.id}`} to="/coach/bookings">
                    <Card className="flex justify-between items-start">
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-ink-900 truncate">
                          {b.clientFullName}
                        </p>
                        <p className="text-xs text-ink-500">{when}</p>
                        <p className="text-xs text-ink-500">
                          Session · {(b.deliveryMode
                            ? b.deliveryMode === 'ONLINE'
                            : b.sessionType.includes('ONLINE')) ? t('deliveryMode.online') : t('deliveryMode.inPerson')}
                        </p>
                      </div>
                      <StatusBadge status={b.status} />
                    </Card>
                  </Link>
                )
              }

              const c = item.cls
              const taken = c.totalSlots - c.availableSlots
              return (
                <Link key={`c-${c.id}`} to="/coach/bookings?tab=classes">
                  <Card className="flex justify-between items-start">
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-ink-900 truncate">{c.className}</p>
                      <p className="text-xs text-ink-500">{when}</p>
                      <p className="text-xs text-ink-500 truncate">
                        Class{c.gymName ? ` · ${c.gymName}` : ''} · {taken}/{c.totalSlots} booked
                      </p>
                    </div>
                    <Badge tone="teal">{t('penalty.classFallback')}</Badge>
                  </Card>
                </Link>
              )
            })}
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
  to, count, labelKey, icon, loading, emptyLabel,
}: {
  to: string
  count: number
  /** Plural-aware key; the count is wrapped in <1> so the bold number can sit
   *  wherever the language puts it. */
  labelKey: string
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
      <div className="w-9 h-9 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
        {icon}
      </div>
      <p className="flex-1 text-sm text-ink-900">
        {count === 0 ? emptyLabel : (
          <Trans i18nKey={labelKey} count={count} components={{ 1: <span className="font-bold" /> }} />
        )}
      </p>
      {count > 0 && <ChevronRightIcon />}
    </Link>
  )
}
