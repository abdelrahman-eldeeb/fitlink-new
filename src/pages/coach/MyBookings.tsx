import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar, Check, Clock, HeartPulse, Phone, UserRound } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Segmented } from '../../components/Segmented'
import { StatusTabs } from '../../components/CoachUI'
import { Badge } from '../../components/Badge'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import { isCompletedBooking, isUpcomingBooking } from '../../lib/bookingLifecycle'
import { EmptyState } from '../../components/EmptyState'
import { RescheduleWidget } from '../../components/RescheduleWidget'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { ClientSearchField, DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { matchesName, dayKey } from '../../lib/lifecycle'
import { coachShareOf, coachSharePercentage, isSharedRevenue } from '../../lib/revenueShare'
import { useAuth } from '../../context/AuthContext'
import { PackageVisitsToComplete } from '../../components/PackageVisitsToComplete'
import { bookingsApi } from '../../api/bookings'
import { workoutRequestsApi } from '../../api/workoutRequests'
import { coachesApi } from '../../api/coaches'
import { disputesApi } from '../../api/admin'
import { CoachMyClasses } from './MyClasses'
import type { BookingResponse, DisputeResponse } from '../../types'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { ExternalBadge, ExternalClientDialog } from '../../components/ExternalBooking'
import { CoachMyHealth } from '../../components/CoachMyHealth'

function isFuture(str: string) { return new Date(str) > new Date() }

/* Upcoming holds UPCOMING, ACTIVE and ATTENDED; Completed holds COMPLETED —
   the server's lifecycleStatus, not this device's clock (owner decision
   2026-09-23). The old "Pending" tab and the device-local "marked done" set
   are gone: a session is done when the server says COMPLETED, and only the
   coach's Mark as completed, after a scan, makes it so. */
type StatusTab = 'upcoming' | 'completed'
type TypeTab   = 'sessions' | 'classes'

export function CoachMyBookings() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  /* Booking ids the client has asked a plan for. One call for the whole list
     rather than one per card, which is what the coach-and-status index on
     workout_plan_requests exists for. */
  const [planRequested, setPlanRequested] = useState<Set<number>>(new Set())
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')
  const [query, setQuery] = useState('')
  const [day, setDay] = useState<string>(ALL_DAYS)
  // Which upcoming session's "Client's health" is open; read only on opening.
  const [healthOpenFor, setHealthOpenFor] = useState<number | null>(null)
  const [searchParams, setSearchParams] = useSearchParams()
  /* Home's "N classes today" row links here with ?tab=classes, so landing on
     the Sessions tab would drop the coach one tap short of what they clicked. */
  const [typeTab, setTypeTab]     = useState<TypeTab>(
    searchParams.get('tab') === 'classes' ? 'classes' : 'sessions')
  /* Only a gym-affiliated coach is ever assigned classes, so the toggle is
     hidden for independents rather than offering a permanently empty tab. */
  const [isAffiliated, setIsAffiliated] = useState(false)
  /* The GYM's cut, which is how the backend stores it — null when independent.
     Every price on this page is shown net of it. */
  const [gymSharePct, setGymSharePct] = useState<number | null>(null)
  const { showToast } = useToast()

  // Modals
  const [cancelBookingId, setCancelBookingId] = useState<number | null>(null)
  const [cancelling, setCancelling] = useState(false)
  /* An external booking whose name or phone is being corrected (phase_bq). */
  const [editingExternal, setEditingExternal] = useState<BookingResponse | null>(null)
  const cancellingExternal = bookings.find(b => b.id === cancelBookingId)?.bookingSource === 'EXTERNAL'


  async function load() {
    if (!profileId) return
    try {
      const list = await bookingsApi.listForCoach(profileId)
      setBookings(list)

      // Best-effort: a failure here costs the badge, not the bookings list.
      workoutRequestsApi.listPendingForCoach(profileId)
        .then(rs => setPlanRequested(new Set(rs.map(r => r.bookingId))))
        .catch(() => {})

      const settled = await Promise.allSettled(
        // An external booking has no client to raise a dispute.
        list.filter(b => b.status === 'CONFIRMED' && b.bookingSource !== 'EXTERNAL')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ id: b.id, dispute: d })))
      )
      const map: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') map[r.value.id] = r.value.dispute })
      setBookingDisputes(map)
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [profileId])

  useEffect(() => {
    if (!profileId) return
    coachesApi.getById(profileId)
      .then(c => {
        setIsAffiliated(!c.isIndependent)
        setGymSharePct(c.gymRevenueSharePercentage)
      })
      .catch(() => { setIsAffiliated(false); setGymSharePct(null) })
  }, [profileId])

  /* Arriving from a slot on the Availability page (?slotId=) narrows the list
     to that slot's bookings, so "who is in this slot" is one tap away. */
  const slotFilter = searchParams.get('slotId')
  const slotFilterId = slotFilter ? Number(slotFilter) : null

  const inTab = bookings.filter(b => {
    if (slotFilterId != null && b.availabilitySlotId !== slotFilterId) return false
    return statusTab === 'upcoming' ? isUpcomingBooking(b) : isCompletedBooking(b)
  })

  /* The day dropdown offers the days this tab actually holds, so picking one
     can never land on an empty list. Sorted, and computed before the search
     narrows things — otherwise typing a name would quietly delete days from
     the dropdown underneath the coach's finger. */
  const days = [...new Set(inTab.map(b => dayKey(b.scheduledStart)).filter(Boolean))].sort()
  const filtered = inTab.filter(b =>
    matchesName(b.clientFullName, query)
    && (day === ALL_DAYS || dayKey(b.scheduledStart) === day))

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      // Shown completed only once the server has said so — load() re-reads it.
      await bookingsApi.complete(bookingId)
      showToast(t('coach.bookings.markedCompleted'))
      await load()
    } catch (e: any) { showToast(e?.message || t('coach.bookings.markFailed'), 'error') }
    finally { setBusyId(null) }
  }

  async function handleCoachCancel() {
    if (!profileId || cancelBookingId === null) return
    setCancelling(true)
    try {
      await bookingsApi.coachCancel(cancelBookingId, profileId)
      setCancelBookingId(null)
      showToast(t(cancellingExternal ? 'external.cancelled' : 'coach.bookings.cancelled'))
      await load()
    } catch (e: any) {
      showToast(e?.message || t(cancellingExternal ? 'external.cancelFailed' : 'coach.bookings.cancelFailed'), 'error')
    } finally {
      setCancelling(false)
    }
  }

  async function handleEditExternal(req: { clientName: string; clientPhone: string }) {
    if (!profileId || !editingExternal) return
    await bookingsApi.updateExternal(profileId, editingExternal.id, req)
    setEditingExternal(null)
    showToast(t('external.updated'))
    await load()
  }

  return (
    <div>
      <TopHeader title={t('client.profile.myBookings.title')} subtitle={t('coach.bookings.subtitle')} showBack={false} />
      <div className="px-5 mt-3 empty:hidden"><InPersonPausedNotice /></div>
      {/* Make the narrowed view obvious and easy to leave — otherwise an empty
          tab looks like the coach has no bookings at all. */}
      {slotFilterId != null && (
        <div className="mx-5 mt-3 flex items-center justify-between gap-3 rounded-card
                        bg-surface-tint-1 px-3 py-2">
          <p className="text-xs text-brand-strong">{t('coach.bookings.oneSlotOnly')}</p>
          <button
            onClick={() => setSearchParams({})}
            className="text-xs font-semibold text-brand flex-shrink-0">
            {t('coach.bookings.showAll')}
          </button>
        </div>
      )}
      <div className="px-5 pb-6 pt-4">

        {/* Package walk-ins the coach still has to complete (phase_bs). */}
        {profileId && <PackageVisitsToComplete coachProfileId={profileId} />}

        {/* Type toggle: Sessions | Classes — the same split the client's
            bookings page uses. Only affiliated coaches get assigned classes, so
            an independent coach never sees the toggle at all rather than
            being offered a tab that is always empty. */}
        {isAffiliated && (
          <div className="mb-4">
            <Segmented value={typeTab} onChange={v => setTypeTab(v as TypeTab)}
              options={(['sessions', 'classes'] as TypeTab[]).map(tab => ({
                value: tab, label: t(tab === 'sessions' ? 'nav.sessions' : 'nav.classes'),
              }))} />
          </div>
        )}

        {/* Classes bring their own upcoming/completed tabs and accept/decline
            actions, so the session status toggle below steps aside for them. */}
        {typeTab === 'classes' ? <CoachMyClasses embedded /> : (
        <>
        {/* Status toggle: Upcoming | Completed */}
        {/* Day resets with the tab: a day that exists among upcoming sessions
            usually doesn't among completed ones. */}
        <div className="mb-4">
          <StatusTabs value={statusTab} onChange={v => { setStatusTab(v); setDay(ALL_DAYS) }}
            options={(['upcoming', 'completed'] as StatusTab[]).map(v => ({
              value: v, label: t(`bookings.tab.${v}`),
              count: bookings.filter(b => (slotFilterId == null || b.availabilitySlotId === slotFilterId)
                && (v === 'upcoming' ? isUpcomingBooking(b) : isCompletedBooking(b))).length,
            }))} />
        </div>

        {/* Present whenever the tab holds anything, for every coach. Hiding
            these on short lists made the day dropdown look like a feature some
            coaches got and others didn't, rather than one that simply had
            nothing to narrow. */}
        {inTab.length > 0 && (
          <div className="space-y-2 mb-4">
            <ClientSearchField value={query} onChange={setQuery} />
            {days.length > 0 && <DayFilter value={day} onChange={setDay} days={days} />}
          </div>
        )}

        {loading ? (
          <SkeletonList rows={3} />
        ) : filtered.length === 0 ? (
          /* An empty list because of the filters is a different message from
             an empty tab — "no sessions yet" alongside a search box the coach
             just typed into reads as a bug. */
          inTab.length > 0 ? (
            <EmptyState
              icon={<Calendar className="w-6 h-6 text-brand" />}
              title={t('filters.noMatches')}
            />
          ) : (
            <EmptyState
              icon={<Calendar className="w-6 h-6 text-brand" />}
              title={t(`coach.bookings.empty.${statusTab}`)}
              description={statusTab === 'upcoming' ? t('coach.bookings.emptyHint') : undefined}
              action={statusTab === 'upcoming' ? { label: t('coach.bookings.setAvailability'), to: '/coach/availability' } : undefined}
            />
          )
        ) : (
          <ul className="divide-y divide-ink-100 -mt-1">
            {filtered.map((b) => {
              const dispute = bookingDisputes[b.id]
              /* Booked by the coach outside FitLink (phase_bq): a name and a
                 phone holding one seat. No payment, plan, reschedule or scan —
                 the coach edits it and cancels it at any time. Never completed
                 (owner, 2026-09-24): completion clears money for admin to send,
                 and FitLink holds none for it. */
              const external = b.bookingSource === 'EXTERNAL'
              return (
                <li key={b.id} className="py-4">
                  <div className="flex justify-between items-start gap-2 mb-0.5">
                    <p className="text-[15px] font-bold text-ink-900">
                      {fmt.date(b.scheduledStart, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                      <span className="font-semibold text-ink-500"> · {fmt.time(b.scheduledStart, { hour: '2-digit', minute: '2-digit' })}</span>
                    </p>
                    <div className="flex items-center gap-1.5">
                      {external && <ExternalBadge />}
                      {dispute && dispute.status === 'OPEN'
                        ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                        : <BookingStatusBadge status={b.lifecycleStatus} />
                      }
                    </div>
                  </div>
                  <p className="text-sm text-ink-500">
                    {/* deliveryMode is the slot's own flag; sessionType alone
                        labelled every in-person type but the legacy IN_PERSON
                        as Online. Same rule as the client's list, so the two
                        sides of a session never disagree about its format. */}
                    {(b.deliveryMode
                      ? b.deliveryMode === 'ONLINE'
                      : b.sessionType.includes('ONLINE')) ? t('deliveryMode.online') : t('deliveryMode.inPerson')}
                    {' · '}
                    {/* An affiliated coach sees what they keep, not what the
                        client paid — the gym's cut never reaches them, so the
                        gross figure was never their number. */}
                    {external ? `${t('external.payment')}: ${t('external.paymentNotApplicable')}`
                      : fmt.egp(coachShareOf(b.price, gymSharePct))}
                    {!external && isSharedRevenue(gymSharePct) && (
                      <span className="text-ink-500">
                        {' '}{t('coach.bookings.yourShare', { percent: coachSharePercentage(gymSharePct) })}
                      </span>
                    )}
                  </p>
                  <p className="text-sm text-ink-900 font-semibold mt-1.5 flex items-center gap-1.5 flex-wrap">
                    <UserRound className="w-4 h-4 text-ink-500" aria-hidden />
                    {b.clientFullName}
                    {/* The profile opens once the coach has run a session with
                        the client or sold them a package — an upcoming booking
                        alone does not open it (owner, 2026-09-18), so the link
                        follows the server's answer instead of the status and
                        never lands on "not found". */}
                    {b.clientProfileReachable && b.status !== 'CANCELLED' && !dispute && (
                      <>
                        {' · '}
                        <Link to={`/coach/clients/${b.clientProfileId}/profile`} className="text-brand font-semibold">
                          {t('coach.clients.viewProfile')}
                        </Link>
                      </>
                    )}
                  </p>
                  {/* Before the session: the client's My Health, if they share it
                      (phase_cg). Offered on every upcoming session with a FitLink
                      client; whether there is anything to see is the server's
                      call, and it is read only when opened. */}
                  {!external && b.clientProfileId != null && b.status === 'CONFIRMED'
                    && new Date(b.scheduledEnd).getTime() > Date.now() && (
                    <div className="mt-2">
                      <button type="button" aria-expanded={healthOpenFor === b.id}
                        onClick={() => setHealthOpenFor(healthOpenFor === b.id ? null : b.id)}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1 py-1 -my-1">
                        <HeartPulse className="w-3.5 h-3.5" aria-hidden /> {t('coach.myHealth.preSession')}
                      </button>
                      {healthOpenFor === b.id && (
                        <div className="mt-3"><CoachMyHealth clientProfileId={b.clientProfileId} /></div>
                      )}
                    </div>
                  )}
                  {/* Sent while the booking is on or done, gone once cancelled. */}
                  {b.clientPhoneNumber && (
                    <a href={`tel:${b.clientPhoneNumber}`}
                      aria-label={t('coach.bookings.callClient', { name: b.clientFullName })}
                      className="py-1 -my-1 me-4 text-xs text-brand font-medium inline-flex items-center gap-1">
                      <Phone className="w-3.5 h-3.5" /> <span dir="ltr">{b.clientPhoneNumber}</span>
                    </a>
                  )}

                  {dispute?.resolvedAt && (
                    <div className={`mt-2 rounded-xl p-3 text-xs ${
                      dispute.refundIssued
                        ? 'bg-surface-tint-1'
                        : 'bg-amber-50'
                    }`}>
                      <p className={`font-semibold inline-flex items-center gap-1 ${
                        dispute.refundIssued ? 'text-brand' : 'text-amber-700'
                      }`}>
                        {dispute.refundIssued
                          ? <><Check className="w-3.5 h-3.5" /> {t('dispute.refundIssued')}</>
                          : t('dispute.noRefund')}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}
                  {dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2 inline-flex items-center gap-1">
                      <Clock className="w-3.5 h-3.5" /> {t('coach.bookings.underReview')}
                    </p>
                  )}

                  {external && b.status === 'CONFIRMED' && (
                    <div className="flex items-center justify-between gap-3 mt-2">
                      <button onClick={() => setEditingExternal(b)}
                        className="text-xs text-brand font-semibold">
                        {t('external.edit')}
                      </button>
                      {/* No window: the coach frees the seat whenever they like. */}
                      <button onClick={() => setCancelBookingId(b.id)}
                        className="text-xs text-red-600 font-semibold">
                        {t('external.cancel')}
                      </button>
                    </div>
                  )}
                  {!external && b.status === 'CONFIRMED' && isFuture(b.scheduledEnd) && (
                    <div className="flex items-center justify-between mt-2">
                      <Link
                        to={`/coach/bookings/${b.id}/plan`}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1.5"
                      >
                        {/* The client asked for this one. Saving the plan is
                            what answers them — there is no accept step. */}
                        {planRequested.has(b.id) && (
                          <span className="inline-flex items-center px-2 py-0.5 rounded-pill
                                           bg-amber-100 text-amber-700 text-[11px] font-semibold">
                            {t('coach.bookings.planRequested')}
                          </span>
                        )}
                        {t('coach.bookings.manageWorkoutPlan')} →
                      </Link>
                      {b.lifecycleStatus === 'UPCOMING' && (
                        <button onClick={() => setCancelBookingId(b.id)}
                          className="text-xs text-red-600 font-semibold">
                          {t('coach.bookings.cancelSession')}
                        </button>
                      )}
                    </div>
                  )}
                  {!external && b.lifecycleStatus === 'UPCOMING' && profileId && (
                    <RescheduleWidget booking={b} myRole="COACH" myProfileId={profileId} onChanged={load} />
                  )}
                  {!external && b.status === 'COMPLETED' && (
                    <Link
                      to={`/coach/bookings/${b.id}/plan`}
                      className="text-xs text-brand font-semibold mt-2 inline-block"
                    >
                      {t('coach.bookings.viewWorkoutPlan')} →
                    </Link>
                  )}

                  {/* Marking the session done is the coach's side of a past
                      booking. Reporting a problem is not: a dispute counts
                      against whoever provided the session, so the button that
                      used to sit here raised one against this coach's own
                      account and moved them toward auto-suspension. The
                      client's dispute is still shown above; raising one is
                      theirs. */}
                  {/* ATTENDED -> COMPLETED is the coach's to do, and only after the
                      client's QR was scanned; the server refuses anything else.
                      A session that has started without a scan says how to get
                      there instead of offering a button that would be refused. */}
                  {b.lifecycleStatus === 'ATTENDED' && !dispute && (
                    <div className="flex gap-3 mt-2">
                      <button onClick={() => handleComplete(b.id)}
                        disabled={busyId === `complete-${b.id}`}
                        className="h-9 px-4 rounded-pill bg-brand-fill text-on-fill text-xs font-semibold disabled:opacity-60">
                        {busyId === `complete-${b.id}` ? t('common.saving') : t('coach.sessionPrompt.markCompleted')}
                      </button>
                    </div>
                  )}
                  {!external && b.lifecycleStatus === 'ACTIVE' && (
                    <p className="text-xs text-ink-500 mt-2">
                      {t('coach.bookings.scanToCheckIn')}{' '}
                      <Link to="/coach/scan" className="text-brand font-semibold">{t('coach.bookings.openScanner')} →</Link>
                    </p>
                  )}
                </li>
              )
            })}
          </ul>
        )}
        </>
        )}
      </div>

      {cancelBookingId !== null && (
        <Dialog alert label={t('coach.bookings.cancelTitle')}
          onClose={cancelling ? undefined : () => setCancelBookingId(null)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">
              {t(cancellingExternal ? 'external.cancelTitle' : 'coach.bookings.cancelTitle')}
            </p>
            <p className="text-sm text-ink-500 mb-4">
              {t(cancellingExternal ? 'external.cancelBody' : 'coach.bookings.cancelBody')}
            </p>
            <div className="flex gap-3">
              <button
                className="flex-1 h-11 rounded-pill border border-line text-ink-700 text-sm font-semibold"
                onClick={() => setCancelBookingId(null)}>
                {t(cancellingExternal ? 'external.keep' : 'coach.bookings.keepSession')}
              </button>
              <button
                className="flex-1 h-11 rounded-pill bg-danger-fill text-white text-sm font-semibold disabled:opacity-60"
                disabled={cancelling} onClick={handleCoachCancel}>
                {cancelling ? t('coach.availability.cancelling')
                  : t(cancellingExternal ? 'external.cancel' : 'coach.bookings.cancelSession')}
              </button>
            </div>
          </div>
        </Dialog>
      )}

      {editingExternal && (
        <ExternalClientDialog
          title={t('external.edit')}
          submitLabel={t('common.save')}
          initial={{ clientName: editingExternal.clientFullName, clientPhone: editingExternal.clientPhoneNumber ?? '' }}
          onSubmit={handleEditExternal}
          onClose={() => setEditingExternal(null)} />
      )}
    </div>
  )
}
