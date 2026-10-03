import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { ChevronRight, QrCode } from 'lucide-react'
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
import { Button } from '../../components/Button'
import { SectionBody } from '../../components/SectionBody'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { Skeleton } from '../../components/Skeleton'
import { Segmented } from '../../components/Segmented'
import { RevenueDonut, Sheet, DONUT_COLORS, TodayStat, PeriodSelect, compact } from '../../components/CoachUI'
import { BriefcaseIcon, DocumentIcon, CalendarIcon } from '../../components/Icons'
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

  /* Today, in three numbers. Clients are the distinct people in today's
     sessions; revenue is the DAY report, credited money only, like every
     other earnings figure. */
  const todaySection = useSection(
    () => (profileId ? coachesApi.getEarnings(profileId, 'DAY') : null),
    [profileId], null as CoachEarningsResponse | null, t('coach.home.revenueFailed'),
  )
  const clientsToday = new Set(sessionsToday.map(b => b.clientProfileId ?? `x${b.id}`)).size
  const dayIsClear = !bookingsSection.loading && !classesSection.loading
    && sessionsToday.length === 0 && classesToday.length === 0
  const firstName = user?.fullName.split(' ')[0] ?? ''
  const [revenueOpen, setRevenueOpen] = useState(false)
  const earnings = earningsSection.data
  const independent = profile?.isIndependent ?? true

  return (
    <div className="pb-6">
      {/* Same top bar the client's Home has. The inbox is keyed by user id, not
          role, so a coach's assignments, disputes and credit changes land in it. */}
      <div className="flex items-center justify-between px-5 pt-6">
        <FLLogo size={30} />
        <NotificationBell />
      </div>

      {/* Greeting: type-led, with the coach's own photo when they have one. */}
      <header className="px-5 mt-5 flex items-end gap-4">
        <div className="flex-1 min-w-0">
          <p className="text-sm text-ink-500">{t('coach.home.welcomeShort')}</p>
          <h1 className="text-[30px] leading-[1.1] font-bold tracking-tight text-ink-900 truncate">{firstName}</h1>
          <p className="text-sm text-ink-500 mt-1.5">{t('coach.home.todayLine')}</p>
        </div>
        {profile?.photoImage && (
          <img src={profile.photoImage} alt="" className="w-[68px] h-[68px] rounded-[20px] object-cover shrink-0 fl-fade-in" />
        )}
      </header>

      {!profileSection.loading && profile && profile.approvalStatus !== 'APPROVED' && (
        <div className="mx-5 mt-4 border-s-[3px] border-amber-500 ps-3 py-1">
          <p className="text-sm font-semibold text-amber-700">
            {t(profile.approvalStatus === 'PENDING' ? 'coach.home.awaitingApproval' : 'coach.home.applicationRejected')}
          </p>
          <p className="text-xs text-ink-500 mt-0.5">{t('coach.home.approvalHint')}</p>
        </div>
      )}

      {profile?.inPersonPaused && (
        <div className="px-5 mt-3">
          <InPersonPausedNotice profile={profile} />
        </div>
      )}

      {/* The desk's main job, one tap from Home — the one filled surface on
          the screen, so it reads as the primary action at a glance. */}
      <div className="px-5 mt-5">
        <Link to="/coach/scan"
          className="flex items-center gap-4 rounded-[20px] bg-brand-fill text-on-fill px-4 py-4 active:opacity-90 transition-opacity">
          <span className="w-12 h-12 rounded-2xl bg-white/15 flex items-center justify-center shrink-0" aria-hidden>
            <QrCode className="w-6 h-6" />
          </span>
          <span className="flex-1 min-w-0">
            <span className="block font-bold text-[15px]">{t('scanner.homeTitle')}</span>
            <span className="block text-xs opacity-85 mt-0.5">{t('scanner.homeHint')}</span>
          </span>
          <ChevronRight className="w-5 h-5 opacity-85 rtl-mirror" aria-hidden />
        </Link>
      </div>

      {/* Admin-managed promotions (Admin → Banners), coach ones only. */}
      <HomeBanners className="mt-4" />

      {/* Today — three numbers on the page, not in a box. */}
      <section className="px-5 mt-7" aria-labelledby="today-h">
        <div className="flex items-baseline justify-between">
          <h2 id="today-h" className="text-[17px] font-bold text-ink-900">{t('coach.home.todaysOverview')}</h2>
          <p className="text-xs font-medium text-ink-500">{fmt.date(new Date(), { weekday: 'short', day: 'numeric', month: 'short' })}</p>
        </div>
        <dl className="mt-3 grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse">
          <TodayStat label={t('coach.home.stat.sessions')} loading={bookingsSection.loading}
            value={String(sessionsToday.length + classesToday.length)} />
          <TodayStat label={t('coach.home.stat.clients')} loading={bookingsSection.loading}
            value={String(clientsToday)} />
          <TodayStat label={t('coach.home.stat.revenue')} loading={todaySection.loading}
            value={todaySection.data ? fmt.egpWhole(Number(todaySection.data.totalEarnings)) : '—'} small />
        </dl>

        {/* What needs doing, each line a link to where it gets done. Rows with
            nothing in them are dropped — a to-do, not a scoreboard. */}
        <div className="mt-4 divide-y divide-ink-100 empty:hidden">
          <OverviewRow to="/coach/bookings?tab=classes" count={classesToday.length}
            labelKey="coach.home.overview.classesToday" icon={<CalendarIcon active size={18} />} loading={classesSection.loading} />
          <OverviewRow to="/coach/bookings" count={plansOwed.length}
            labelKey="coach.home.overview.plansToWrite" icon={<DocumentIcon active size={18} />} loading={plansSection.loading} />
          <OverviewRow to="/coach/hiring?tab=invites" count={newInvitations.length}
            labelKey="coach.home.overview.newInvitations" icon={<BriefcaseIcon active size={18} />} loading={invitationsSection.loading} />
        </div>

        {dayIsClear && (
          <div className="mt-4 rounded-[20px] bg-ink-100 px-5 py-5 fl-fade-in">
            <p className="font-bold text-ink-900">{t('coach.home.overview.noSessionsToday')}</p>
            <p className="text-sm text-ink-500 mt-0.5">{t('coach.home.clearBody')}</p>
            <Link to="/coach/availability" state={{ view: 'upcoming' }}
              className="mt-3 inline-flex items-center gap-1 text-sm font-semibold text-brand">
              {t('coach.home.viewUpcomingSlots')} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
            </Link>
          </div>
        )}
      </section>

      {/* Revenue — the total and the ring. The breakdown is behind a tap. */}
      <section className="px-5 mt-8" aria-labelledby="revenue-h">
        <div className="flex items-center justify-between">
          <h2 id="revenue-h" className="text-[17px] font-bold text-ink-900">{t('nav.revenue')}</h2>
          <PeriodSelect value={period} onChange={setPeriod} />
        </div>
        <SectionBody section={earningsSection} skeleton={<Skeleton className="mt-4 h-[132px] w-full rounded-[20px]" />}>
          {earnings && (
            <button type="button" onClick={() => setRevenueOpen(true)}
              aria-label={t('coach.revenue.open')}
              className="mt-3 w-full flex items-center gap-4 text-start active:opacity-80 transition-opacity">
              <div className="flex-1 min-w-0">
                <p className="text-xs font-medium text-ink-500">{t(`period.label.${period}`)}</p>
                <p className="text-[26px] leading-tight font-bold tracking-tight text-ink-900 tabular-nums mt-0.5 break-words">
                  <bdi>{fmt.egp(Number(earnings.totalEarnings))}</bdi>
                </p>
                <p className="mt-2 inline-flex items-center gap-1 text-xs font-semibold text-brand">
                  {t('coach.revenue.breakdownCta')} <ChevronRight className="w-3.5 h-3.5 rtl-mirror" aria-hidden />
                </p>
              </div>
              <RevenueDonut size={116} stroke={13} segments={revenueParts(earnings, independent).map(p => p.amount)}>
                <span className="text-[10px] font-semibold text-ink-500 uppercase tracking-wide">EGP</span>
                <span className="text-lg font-bold text-ink-900 tabular-nums leading-tight">
                  {compact(Number(earnings.totalEarnings))}
                </span>
              </RevenueDonut>
            </button>
          )}
        </SectionBody>
      </section>

      {/* US-16b — pending package cancellation decisions */}
      {pendingCancellations.length > 0 && (
        <section className="px-5 mt-8">
          <h2 className="text-[17px] font-bold text-ink-900">{t('coach.home.cancellationsTitle')}</h2>
          <div className="mt-3 divide-y divide-ink-100">
            {pendingCancellations.map(d => (
              <div key={d.id} className="py-3 border-s-[3px] border-amber-500 ps-3">
                <p className="text-sm font-semibold text-ink-900">{d.clientName}</p>
                <p className="text-xs text-ink-500 mt-0.5">{t('coach.home.cancellationBody')}</p>
                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-10 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'RETURN')}>
                    {t('coach.home.returnCredit')}
                  </Button>
                  <Button variant="outline" className="flex-1 h-10 text-sm" disabled={decidingId === d.id}
                    onClick={() => handleDecision(d.id, 'CONSUME')}>
                    {t('coach.home.consumeCredit')}
                  </Button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Next Up — a short agenda: time on the left, who/what on the right. */}
      <section className="px-5 mt-8" aria-labelledby="next-h">
        <div className="flex items-baseline justify-between">
          <h2 id="next-h" className="text-[17px] font-bold text-ink-900">{t('coach.home.nextUp')}</h2>
          {nextUp.length > 0 && (
            <Link to="/coach/bookings" className="text-xs font-semibold text-brand">{t('coach.home.allBookings')}</Link>
          )}
        </div>
        <SectionBody section={bookingsSection} rows={2}>
          {nextUp.length === 0 ? (
            <p className="text-sm text-ink-500 mt-2">{t('coach.home.nothingComing')}</p>
          ) : (
            <ol className="mt-2 divide-y divide-ink-100">
              {nextUp.slice(0, 3).map(item => {
                const day = fmt.date(item.at, { weekday: 'short', day: 'numeric', month: 'short' })
                const time = fmt.time(item.at, { hour: '2-digit', minute: '2-digit' })
                if (item.kind === 'session') {
                  const b = item.booking
                  const online = b.deliveryMode ? b.deliveryMode === 'ONLINE' : b.sessionType.includes('ONLINE')
                  return (
                    <li key={`s-${b.id}`}>
                      <Link to="/coach/bookings" className="flex items-center gap-4 py-3 active:opacity-70">
                        <span className="w-[68px] shrink-0">
                          <span className="block text-sm font-bold text-ink-900 tabular-nums whitespace-nowrap">{time}</span>
                          <span className="block text-[11px] text-ink-500">{day}</span>
                        </span>
                        <span className="flex-1 min-w-0">
                          <span className="block text-sm font-semibold text-ink-900 truncate">{b.clientFullName}</span>
                          <span className="block text-xs text-ink-500">
                            {t('coach.home.sessionKind')} · {t(online ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                          </span>
                        </span>
                        <ChevronRight className="w-4 h-4 text-ink-300 rtl-mirror" aria-hidden />
                      </Link>
                    </li>
                  )
                }
                const c = item.cls
                const taken = c.totalSlots - c.availableSlots
                return (
                  <li key={`c-${c.id}`}>
                    <Link to="/coach/bookings?tab=classes" className="flex items-center gap-4 py-3 active:opacity-70">
                      <span className="w-[68px] shrink-0">
                        <span className="block text-sm font-bold text-ink-900 tabular-nums whitespace-nowrap">{time}</span>
                        <span className="block text-[11px] text-ink-500">{day}</span>
                      </span>
                      <span className="flex-1 min-w-0">
                        <span className="block text-sm font-semibold text-ink-900 truncate">{c.className}</span>
                        <span className="block text-xs text-ink-500 truncate">
                          {t('penalty.classFallback')}{c.gymName ? ` · ${c.gymName}` : ''} · {t('coach.home.booked', { taken, total: c.totalSlots })}
                        </span>
                      </span>
                      <ChevronRight className="w-4 h-4 text-ink-300 rtl-mirror" aria-hidden />
                    </Link>
                  </li>
                )
              })}
            </ol>
          )}
        </SectionBody>
      </section>

      {revenueOpen && profileId && (
        <RevenueSheet coachProfileId={profileId} independent={independent}
          initialPeriod={period} onClose={() => setRevenueOpen(false)} />
      )}
    </div>
  )
}

interface RevenuePart { key: string; labelKey: string; amount: number; count: number | null }

/**
 * The categories a coach's revenue is read in. Independent: sessions and
 * packages. Gym-affiliated: session packages and classes. Money in a
 * category outside the coach's type (an affiliated coach's own online
 * sessions, say) is still listed when it is non-zero — the parts must always
 * add up to the total shown.
 */
function revenueParts(e: CoachEarningsResponse, independent: boolean): RevenuePart[] {
  const sessions = { key: 'sessions', labelKey: 'coach.revenue.sessions', amount: Number(e.sessionEarnings), count: e.sessionCount }
  const classes = { key: 'classes', labelKey: 'coach.revenue.classes', amount: Number(e.classEarnings), count: e.classCount }
  const parts = independent
    ? [sessions, { key: 'packages', labelKey: 'coach.revenue.packages', amount: Number(e.packageEarnings), count: e.packageCount }]
    : [{ key: 'packages', labelKey: 'coach.revenue.sessionPackages', amount: Number(e.packageEarnings), count: e.packageCount }, classes]
  const extra = independent ? classes : sessions
  return extra.amount > 0 ? [...parts, extra] : parts
}

/** The breakdown, one tap from the ring: same colours, now with names. */
function RevenueSheet({ coachProfileId, independent, initialPeriod, onClose }: {
  coachProfileId: number
  independent: boolean
  initialPeriod: ReportPeriod
  onClose: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [period, setPeriod] = useState<ReportPeriod>(initialPeriod)
  const section = useSection(
    () => coachesApi.getEarnings(coachProfileId, period),
    [coachProfileId, period], null as CoachEarningsResponse | null, t('coach.home.revenueFailed'),
  )
  const e = section.data
  const parts = e ? revenueParts(e, independent) : []
  const total = e ? Number(e.totalEarnings) : 0
  return (
    <Sheet label={t('nav.revenue')} onClose={onClose}>
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-bold text-ink-900">{t('nav.revenue')}</h2>
        <p className="text-xs text-ink-500">{t(independent ? 'coach.revenue.independent' : 'coach.revenue.affiliated')}</p>
      </div>
      <div className="mt-3">
        <Segmented value={period} onChange={v => setPeriod(v as ReportPeriod)}
          options={(['DAY', 'WEEK', 'MONTH'] as ReportPeriod[]).map(p => ({ value: p, label: t(`period.label.${p}`) }))} />
      </div>
      <SectionBody section={section} skeleton={<Skeleton className="mt-5 h-40 w-full rounded-2xl" />}>
        {e && (
          <div className="mt-5 flex items-center gap-5 fl-fade-in" key={period}>
            <RevenueDonut segments={parts.map(p => p.amount)} size={120} stroke={13}>
              <span className="text-[10px] font-semibold text-ink-500 uppercase tracking-wide">EGP</span>
              <span className="text-base font-bold text-ink-900 tabular-nums">{compact(total)}</span>
            </RevenueDonut>
            <ul className="flex-1 min-w-0 space-y-3">
              {parts.map((p, i) => (
                <li key={p.key} className="flex items-start gap-2.5">
                  <span aria-hidden className="mt-1.5 w-2.5 h-2.5 rounded-full shrink-0"
                    style={{ background: DONUT_COLORS[i % DONUT_COLORS.length] }} />
                  <span className="flex-1 min-w-0">
                    <span className="block text-sm font-semibold text-ink-900">{t(p.labelKey)}</span>
                    <span className="block text-xs text-ink-500 tabular-nums">
                      <bdi>{fmt.egp(p.amount)}</bdi>
                      {total > 0 && ` · ${Math.round((p.amount / total) * 100)}%`}
                    </span>
                  </span>
                  {p.count != null && <span className="text-xs font-semibold text-ink-700 tabular-nums">{p.count}×</span>}
                </li>
              ))}
            </ul>
          </div>
        )}
        {e && total === 0 && <p className="text-xs text-ink-500 mt-4">{t('coach.revenue.nothingYet')}</p>}
      </SectionBody>
      <p className="text-[11px] text-ink-500 mt-5">{t('coach.revenue.creditedNote')}</p>
      <Link to="/coach/earnings"
        className="mt-3 h-12 w-full rounded-2xl border border-ink-100 flex items-center justify-center gap-1 text-sm font-semibold text-brand">
        {t('coach.revenue.fullReport')} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
      </Link>
    </Sheet>
  )
}

/**
 * One line of what needs doing today. Renders nothing at all when the count is
 * zero — "0 invitations" is not a task.
 */
function OverviewRow({ to, count, labelKey, icon, loading }: {
  to: string
  count: number
  /** Plural-aware key; the count is wrapped in <1> so the bold number can sit
   *  wherever the language puts it. */
  labelKey: string
  icon: React.ReactNode
  loading: boolean
}) {
  if (loading || count === 0) return null
  return (
    <Link to={to} className="flex items-center gap-3 py-3 active:opacity-70 transition-opacity">
      <span className="w-8 h-8 rounded-xl bg-surface-tint-1 flex items-center justify-center shrink-0">{icon}</span>
      <p className="flex-1 text-sm text-ink-900">
        <Trans i18nKey={labelKey} count={count} components={{ 1: <span className="font-bold" /> }} />
      </p>
      <ChevronRight className="w-4 h-4 text-ink-300 rtl-mirror" aria-hidden />
    </Link>
  )
}
