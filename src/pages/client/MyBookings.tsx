import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Check, Clock, Dumbbell } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { RefundIssuedText } from '../../components/RefundIssuedText'
import { Badge, StatusBadge } from '../../components/Badge'
import { Button } from '../../components/Button'
import { CalendarIcon, UsersIcon } from '../../components/Icons'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { CardRating } from '../../components/CardRating'
import { reviewTargetNote } from '../../lib/rating'
import { RescheduleWidget } from '../../components/RescheduleWidget'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { useMyRatings } from '../../hooks/useMyRatings'
import {
  CLASS_DONE_KEY, CLASS_RATED_KEY, SESSION_DONE_KEY, getDone, markDone,
} from '../../lib/rating'
import { bookingsApi } from '../../api/bookings'
import { schedulesApi } from '../../api/schedules'
import type { ClientClassRegistration } from '../../api/schedules'
import { disputesApi } from '../../api/admin'
import { rescheduleApi } from '../../api/reschedule'
import { workoutsApi } from '../../api/workouts'
import type {
  BookingResponse, DisputeResponse, MyRatingsResponse, RescheduleRequestResponse,
  WorkoutPlanResponse,
} from '../../types'

// ── Helpers ───────────────────────────────────────────────────────────────────

function isPast(str: string)   { return new Date(str) < new Date() }
function isFuture(str: string) { return new Date(str) > new Date() }
function classEnd(r: ClientClassRegistration)   { return `${r.classDate}T${r.endTime}` }
function classStart(r: ClientClassRegistration) { return `${r.classDate}T${r.startTime}` }
// US-22a — mirrors the backend's CancellationWindow (2 hours), UX hint only.
function isWithinPenaltyWindow(str: string) {
  return new Date(str) < new Date(Date.now() + 2 * 60 * 60 * 1000)
}

// The same sets the layout-level rating popup reads — see src/lib/rating.ts.
// Acknowledging a session or class in either place has to settle it in the other.
const getSessionDone = () => getDone(SESSION_DONE_KEY)
const getClassDone   = () => getDone(CLASS_DONE_KEY)
const markClassDone  = (id: number) => markDone(CLASS_DONE_KEY, id)
const markClassRated = (id: number) => markDone(CLASS_RATED_KEY, id)

/**
 * Where a class review can still land, and what to call that.
 *
 * The two caps are independent — one written review per gym, one per coach —
 * so a client who has already reviewed the coach can still review the gym and
 * vice versa. The box stays as long as at least one side can take it, and the
 * note says which, so a half-eligible review isn't misread as covering both.
 * Same rule ClassRatingPopup applies; the ids come from the batched my-ratings
 * call instead of a per-class eligibility fetch.
 */
function classReviewEligibility(r: ClientClassRegistration, my: MyRatingsResponse) {
  const gymOk = !my.reviewedGymIds.includes(r.gymId)
  const coachOk = r.coachProfileId != null && !my.reviewedCoachIds.includes(r.coachProfileId)
  return {
    canWrite: gymOk || coachOk,
    gym: gymOk,
    coachName: coachOk ? r.coachName : null,
  }
}

// ── Filter types ──────────────────────────────────────────────────────────────

type TypeTab   = 'sessions' | 'classes'
type StatusTab = 'upcoming' | 'pending' | 'completed'

// ── Component ─────────────────────────────────────────────────────────────────

export function ClientMyBookings() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId, user } = useAuth()
  const [bookings, setBookings]   = useState<BookingResponse[]>([])
  const [classRegs, setClassRegs] = useState<ClientClassRegistration[]>([])
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  /** Keyed by bookingId, holding only the client's own PENDING proposal — the
   *  thing that makes a session read as waiting on the coach. */
  const [bookingReschedules, setBookingReschedules] =
    useState<Record<number, RescheduleRequestResponse>>({})
  const [classDisputes,   setClassDisputes]   = useState<Record<number, DisputeResponse>>({})
  const [sessionsLoading, setSessionsLoading] = useState(true)
  const [classesLoading, setClassesLoading]   = useState(true)
  const [busyId, setBusyId]       = useState<string | null>(null)
  const { showToast } = useToast()
  // Stars this client has already given, plus the one-tap way to give them.
  const {
    myRatings, busyKey, loadError: ratingsError, reload: reloadRatings,
    rateSession, rateClass,
  } = useMyRatings(profileId)

  // Filter state
  const [typeTab,   setTypeTab]   = useState<TypeTab>('sessions')
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')

  // Modals
  // One written review per coach and per gym — checked up front so the box is
  // hidden rather than the client's text being quietly dropped on submit.
  const [disputeClassReg, setDisputeClassReg]       = useState<ClientClassRegistration | null>(null)
  const [disputeBookingId, setDisputeBookingId]     = useState<number | null>(null)
  const [cancelBookingId, setCancelBookingId]       = useState<number | null>(null)
  const [cancelClassReg, setCancelClassReg]         = useState<ClientClassRegistration | null>(null)

  // Workout plan preview, expandable per booking (alongside the booking, not
  // gated behind session completion — that's My Progress's job instead).
  const [expandedPlanId, setExpandedPlanId] = useState<number | null>(null)
  const [planByBooking, setPlanByBooking] = useState<Record<number, WorkoutPlanResponse | null>>({})


  async function toggleWorkoutPlan(bookingId: number) {
    if (expandedPlanId === bookingId) {
      setExpandedPlanId(null)
      return
    }
    setExpandedPlanId(bookingId)
    if (!(bookingId in planByBooking)) {
      const plan = await workoutsApi.getPlanForBooking(bookingId).catch(() => null)
      setPlanByBooking(prev => ({ ...prev, [bookingId]: plan }))
    }
  }

  /* Sessions and classes are separate tabs fed by separate endpoints, each
     followed by its own fan-out of dispute lookups. They used to share one
     Promise.all and one loading flag, so the Sessions tab — the default —
     waited on every class registration and every class dispute before it could
     render a thing. Two chains now, one per tab. */

  async function loadSessions() {
    if (!profileId) return
    setSessionsLoading(true)
    try {
      const list = await bookingsApi.listForClient(profileId)
      setBookings(list)

      // COMPLETED sessions are looked up too, not just CONFIRMED ones: a low
      // rating can raise a problem report after the session is over, and the
      // card has to know one already exists before offering to raise another.
      const settled = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED' || b.status === 'COMPLETED')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ id: b.id, dispute: d })))
      )
      const bMap: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') bMap[r.value.id] = r.value.dispute })
      setBookingDisputes(bMap)

      // Only the still-upcoming ones: a reschedule request on a session that has
      // already happened can't be waiting on anybody, and this is a fan-out of
      // one request per booking either way.
      const rescheduleSettled = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED' && isFuture(b.scheduledStart))
          .map(b => rescheduleApi.listForBooking(b.id).then(rs => ({ id: b.id, requests: rs })))
      )
      const rMap: Record<number, RescheduleRequestResponse> = {}
      rescheduleSettled.forEach(r => {
        if (r.status !== 'fulfilled') return
        // The client's own proposal, still unanswered. A coach-proposed one is
        // deliberately excluded: that is waiting on the *client*, so it belongs
        // in Upcoming where they can act on it, not in Pending.
        const mine = r.value.requests.find(
          req => req.status === 'PENDING' && req.requestedBy === 'CLIENT')
        if (mine) rMap[r.value.id] = mine
      })
      setBookingReschedules(rMap)
    } finally { setSessionsLoading(false) }
  }

  async function loadClasses() {
    if (!profileId) return
    setClassesLoading(true)
    try {
      const regs = await schedulesApi.getClientRegistrations(profileId)
        .catch(() => [] as ClientClassRegistration[])
      setClassRegs(regs)

      // ATTENDED registrations included for the same reason as COMPLETED
      // sessions above — rating a class is what flips it to ATTENDED, and the
      // report offer sits on the rated card.
      const classSettled = await Promise.allSettled(
        regs.filter(r => r.status !== 'CANCELLED')
          .map(r => disputesApi.getByClassRegId(r.id).then(d => ({ id: r.id, dispute: d })))
      )
      const cMap: Record<number, DisputeResponse> = {}
      classSettled.forEach(r => { if (r.status === 'fulfilled') cMap[r.value.id] = r.value.dispute })
      setClassDisputes(cMap)

    } finally { setClassesLoading(false) }
  }

  async function load() {
    await Promise.all([loadSessions(), loadClasses()])
  }

  useEffect(() => { load() }, [profileId])

  // ── Filter logic ───────────────────────────────────────────────────────────

  const filteredSessions = bookings.filter(b => {
    const dispute = bookingDisputes[b.id]
    const awaitingReview = !!dispute && dispute.status === 'OPEN'
    const disputeResolved = !!dispute && !!dispute.resolvedAt
    // A move the client asked for that the coach hasn't answered yet. The
    // session is still on at its original time, but it isn't settled either, so
    // it reads as pending rather than upcoming.
    const awaitingCoachReschedule = !!bookingReschedules[b.id]
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && isFuture(b.scheduledStart) && !awaitingCoachReschedule
    } else if (statusTab === 'pending') {
      // Ongoing (started but not ended), past-but-unfinalized, or waiting on a
      // coach's answer to a reschedule.
      //
      // Reported sessions used to sit here too. They now have their own page
      // under the profile — an open report waits on an admin, often for days,
      // and burying it in a tab that also holds "your session is running right
      // now" meant the client had nowhere to watch it. See client/Reports.tsx.
      return awaitingCoachReschedule
        || (b.status === 'CONFIRMED' && isPast(b.scheduledStart) && !disputeResolved && !awaitingReview)
    } else {
      // A resolved dispute (refund or not) always counts as completed
      return !awaitingReview && (
        b.status === 'COMPLETED' ||
        b.status === 'CANCELLED' ||
        disputeResolved ||
        (b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && getSessionDone().has(b.id))
      )
    }
  })

  const filteredClasses = classRegs.filter(r => {
    const classDispute = classDisputes[r.id]
    const awaitingReview = !!classDispute && !classDispute.resolvedAt
    const disputeResolved = !!classDispute && !!classDispute.resolvedAt
    if (statusTab === 'upcoming') {
      return r.status === 'REGISTERED' && isFuture(classStart(r))
    } else if (statusTab === 'pending') {
      // Ongoing only — started but not ended. Reported classes moved out to the
      // Reported sessions page for the same reason reported sessions did.
      return r.status === 'REGISTERED' && isPast(classStart(r)) && isFuture(classEnd(r)) && !awaitingReview
    } else {
      // Completed: class has fully ended OR was cancelled, or a resolved dispute (refund or not).
      //
      // Ending is enough — it used to also require the local "done" set, which
      // left a past class nobody had acknowledged falling through all three
      // tabs and reachable only from the popup. Now that the card carries the
      // rating, that class has to be somewhere the client can actually find it.
      // Upcoming and Pending both require the end time to still be ahead, so
      // nothing lands in two tabs at once.
      return !awaitingReview && (r.status === 'CANCELLED' || disputeResolved || isPast(classEnd(r)))
    }
  })

  // ── Actions ────────────────────────────────────────────────────────────────

  async function handleCancelBooking(bookingId: number) {
    setBusyId(`cancel-${bookingId}`)
    try {
      await bookingsApi.cancel(bookingId)
      setCancelBookingId(null); showToast(t('client.myBookings.bookingCancelled'))
      await load()
    } catch (e: any) { showToast(e?.message || t('client.myBookings.cancelFailed'), 'error') }
    finally { setBusyId(null) }
  }

  async function handleCancelClass() {
    if (!cancelClassReg || !profileId) return
    setBusyId(`cancel-class-${cancelClassReg.id}`)
    try {
      await schedulesApi.cancelRegistration(cancelClassReg.classScheduleId, profileId)
      setCancelClassReg(null); showToast(t('client.myBookings.registrationCancelled'))
      await load()
    } catch (e: any) { showToast(e?.message || t('client.myBookings.cancelFailed'), 'error') }
    finally { setBusyId(null) }
  }

  async function handleRaiseClassDispute(reason: string) {
    if (!user || !disputeClassReg) return
    const reg = disputeClassReg
    setDisputeClassReg(null)
    // Marked rated too: a client who reported a problem has said their piece,
    // and the layout-level rating popup reads the same set.
    markClassDone(reg.id)
    markClassRated(reg.id)
    try {
      await disputesApi.raise({ classRegistrationId: reg.id, raisedByUserId: user.id, reason })
      showToast(t('rating.issueReported'))
      await load()
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast(t('rating.issueReported')); await load()
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  async function handleRedeem(disputeId: number) {
    setBusyId(`redeem-${disputeId}`)
    try {
      await disputesApi.redeem(disputeId)
      showToast(t('client.myBookings.refundAdded'))
      await load()
    } catch (e: any) { showToast(e?.message || t('client.myBookings.redeemFailed'), 'error') }
    finally { setBusyId(null) }
  }

  // ── Render ─────────────────────────────────────────────────────────────────

  return (
    <div>
      <TopHeader title={t('client.profile.myBookings.title')} showBack={false} />
      <div className="px-5 pb-6">

        {/* Type toggle: Sessions | Classes */}
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
          {/* `tab`, not `t` — the loop variable used to shadow the translator. */}
          {(['sessions', 'classes'] as TypeTab[]).map(tab => (
            <button key={tab} onClick={() => setTypeTab(tab)}
              className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                typeTab === tab ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-700'
              }`}>
              {t(tab === 'sessions' ? 'nav.sessions' : 'nav.classes')}
            </button>
          ))}
        </div>

        {/* Status toggle: Upcoming | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`bookings.tab.${s}`)}
            </button>
          ))}
        </div>

        {(typeTab === 'sessions' ? sessionsLoading : classesLoading) ? <SkeletonList rows={3} /> : typeTab === 'sessions' ? (
          filteredSessions.length === 0 ? (
            <EmptyState
              icon={<CalendarIcon active size={28} />}
              title={t(`coach.bookings.empty.${statusTab}`)}
              description={statusTab === 'upcoming' ? t('client.myBookings.emptyUpcoming')
                : statusTab === 'pending' ? t('client.myBookings.emptyPending') : ''}
              action={statusTab === 'upcoming' ? { label: t('client.home.findCoach'), to: '/client/explore' } : undefined}
            />
          ) : (
            <div className="space-y-3">
              {filteredSessions.map(b => {
                const dispute = bookingDisputes[b.id]
                const past    = isPast(b.scheduledEnd)
                const future  = isFuture(b.scheduledStart)
                const done    = getSessionDone()
                const finalized = b.status !== 'CONFIRMED' || done.has(b.id)
                const rated   = myRatings.sessionStars[b.id] ?? null
                return (
                  <Card key={b.id}>
                    <div className="flex justify-between items-start mb-1">
                      <p className="font-semibold text-ink-900">
                        {fmt.date(b.scheduledStart, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })}
                      </p>
                      {dispute && dispute.status === 'OPEN'
                        ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                        : <StatusBadge status={b.status} />
                      }
                    </div>
                    <p className="text-sm text-ink-500">
                      {fmt.time(b.scheduledStart, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {' – '}
                      {fmt.time(b.scheduledEnd, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {/* deliveryMode is the slot's own flag. sessionType alone
                          was wrong: only the legacy value is 'IN_PERSON', so an
                          INDIVIDUAL session was being labelled Online. */}
                      {' · '}{(b.deliveryMode
                        ? b.deliveryMode === 'ONLINE'
                        : b.sessionType.includes('ONLINE')) ? t('deliveryMode.online') : t('deliveryMode.inPerson')}
                    </p>
                    <p className="text-sm font-semibold text-brand mt-1">{fmt.egp(Number(b.price))}</p>
                    <Link to={`/client/coach/${b.coachProfileId}`} className="text-xs text-ink-500 font-medium mt-1 inline-block">
                      {t('client.myBookings.viewCoachProfile')}
                    </Link>
                    {/* An in-person session with an affiliated coach happens on
                        their gym's floor, so the gym is part of what was booked.
                        Online sessions have no venue, and an independent coach
                        has no gym — neither gets a link. */}
                    {b.coachGymId && b.deliveryMode !== 'ONLINE' && (
                      <Link to={`/client/gym/${b.coachGymId}`}
                        className="text-xs text-ink-500 font-medium mt-1 inline-block ms-3">
                        {t('client.myBookings.viewGymProfile')}
                      </Link>
                    )}
                    <button onClick={() => toggleWorkoutPlan(b.id)}
                      className="text-xs text-brand font-semibold mt-1 flex items-center gap-1">
                      <Dumbbell className="w-3.5 h-3.5" />
                      {t(expandedPlanId === b.id ? 'client.myBookings.hidePlan' : 'client.myBookings.viewPlan')}
                    </button>
                    {expandedPlanId === b.id && (
                      <div className="mt-2 pt-2 border-t border-ink-100">
                        {planByBooking[b.id] === undefined ? (
                          <p className="text-xs text-ink-500">Loading…</p>
                        ) : planByBooking[b.id] === null ? (
                          <p className="text-xs text-ink-500">{t('client.myBookings.noPlan')}</p>
                        ) : (
                          <div className="space-y-2">
                            {planByBooking[b.id]!.notes && (
                              <p className="text-xs text-ink-500">{planByBooking[b.id]!.notes}</p>
                            )}
                            {planByBooking[b.id]!.exercises.map((ex, i) => (
                              <div key={i} className="flex justify-between text-sm border-t border-ink-100 pt-2 first:border-0 first:pt-0">
                                <span className="text-ink-900 font-medium">{ex.name}</span>
                                <span className="text-ink-500">
                                  {ex.sets ?? '-'}×{ex.reps ?? '-'} · {ex.restSeconds ?? 0}s rest
                                </span>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                    )}

                    {dispute?.resolvedAt && (
                      <div className={`mt-2 rounded-xl p-3 text-xs ${
                        dispute.refundIssued
                          ? 'bg-surface-tint-1 border border-border-brand-subtle'
                          : 'bg-amber-50 border border-amber-100'
                      }`}>
                        <p className={`font-semibold inline-flex items-center gap-1 ${
                          dispute.refundIssued ? 'text-brand' : 'text-amber-700'
                        }`}>
                          {dispute.refundIssued
                            ? <><Check className="w-3.5 h-3.5" /> <RefundIssuedText dispute={dispute} /></>
                            : t('dispute.noRefund')}
                        </p>
                        {dispute.resolutionNotes && (
                          <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                        )}
                        {dispute.refundIssued && !dispute.redeemed && (
                          <Button fullWidth className="h-11 mt-2" disabled={busyId === `redeem-${dispute.id}`}
                            onClick={() => handleRedeem(dispute.id)}>
                            {busyId === `redeem-${dispute.id}` ? t('client.credit.redeeming') : t('client.myBookings.redeemToCredit')}
                          </Button>
                        )}
                        {dispute.refundIssued && dispute.redeemed && (
                          <p className="text-brand font-semibold mt-2 inline-flex items-center gap-1">
                            <Check className="w-3.5 h-3.5" /> {t('client.myBookings.redeemedToCredit')}
                          </p>
                        )}
                      </div>
                    )}
                    {dispute && !dispute.resolvedAt && (
                      <p className="text-xs text-amber-600 font-medium mt-2 inline-flex items-center gap-1">
                        <Clock className="w-3.5 h-3.5" /> {t('coach.bookings.underReview')}
                      </p>
                    )}

                    {/* Same two conditions the rating popup waits on: the
                        session is over, and it was paid for. An already-rated
                        one shows its stars back whatever the tab. */}
                    {(rated != null || (b.status === 'COMPLETED' && past
                      && b.paymentConfirmationStatus === 'CONFIRMED')) && (
                      <CardRating
                        stars={rated}
                        busy={busyKey === `rate-${b.id}`}
                        onRate={async (n, review, report) => {
                          if (await rateSession(b.id, n, review) && report) setDisputeBookingId(b.id)
                        }}
                        canReport
                        reported={!!dispute}
                        onReport={() => setDisputeBookingId(b.id)}
                        prompt={t('client.myBookings.rateSession')}
                        canWriteReview={!myRatings.reviewedCoachIds.includes(b.coachProfileId)}
                        reviewSpentNote={t('client.myBookings.reviewSpentCoach')}
                        unavailable={!!ratingsError}
                        onRetry={reloadRatings}
                      />
                    )}

                    {!finalized && (
                      <div className="flex gap-3 mt-2">
                        {future && (
                          <button onClick={() => setCancelBookingId(b.id)}
                            className="text-xs text-red-600 font-semibold">
                            {t('common.cancel')}
                          </button>
                        )}
                        {past && !dispute && (
                          <button onClick={() => setDisputeBookingId(b.id)}
                            className="text-xs text-red-600 font-semibold">
                            {t('rating.reportProblem')}
                          </button>
                        )}
                      </div>
                    )}
                    {/* Says what the session is waiting on, since from the
                        Pending tab it is otherwise indistinguishable from one
                        that simply hasn't been finalised. */}
                    {bookingReschedules[b.id] && (
                      <p className="text-xs text-ink-500 mt-2 inline-flex items-center gap-1.5">
                        <Clock className="w-3.5 h-3.5 flex-shrink-0 text-ink-400" />
                        {t('client.myBookings.awaitingCoachReschedule')}
                      </p>
                    )}
                    {!finalized && future && profileId && (
                      <RescheduleWidget booking={b} myRole="CLIENT" myProfileId={profileId} onChanged={load} />
                    )}
                  </Card>
                )
              })}
            </div>
          )
        ) : (
          // Classes tab
          filteredClasses.length === 0 ? (
            <EmptyState
              icon={<UsersIcon active size={28} />}
              title={t(`coach.myClasses.empty.${statusTab}`)}
              description={statusTab === 'upcoming' ? t('client.myBookings.emptyClassesUpcoming') : ''}
              action={statusTab === 'upcoming' ? { label: t('client.memberships.browseGyms'), to: '/client/explore?tab=gyms' } : undefined}
            />
          ) : (
            <div className="space-y-3">
              {filteredClasses.map(r => {
                const classDispute = classDisputes[r.id]
                const classRated   = myRatings.classStars[r.id] ?? null
                const classReview  = classReviewEligibility(r, myRatings)
                return (
                  <Card key={r.id}>
                    <div className="flex justify-between items-start mb-1">
                      <p className="font-semibold text-ink-900">{r.className}</p>
                      {classDispute && !classDispute.resolvedAt
                        ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                        : <Badge tone={r.status === 'REGISTERED' ? 'teal' : 'amber'}>{t(`status.${r.status}`, { defaultValue: r.status })}</Badge>
                      }
                    </div>
                    <p className="text-sm text-ink-500">
                      {fmt.date(r.classDate, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                      {' · '}{r.startTime} – {r.endTime}
                    </p>
                    {/* On every tab, not just upcoming — a client looking back at
                        a class they took still wants the gym behind it. */}
                    <Link to={`/client/gym/${r.gymId}`}
                      className="text-xs font-semibold text-brand mt-0.5 inline-block">
                      {r.gymName} · View gym profile →
                    </Link>

                    {classDispute?.resolvedAt && (
                      <div className={`mt-2 rounded-xl p-3 text-xs ${
                        classDispute.refundIssued
                          ? 'bg-surface-tint-1 border border-border-brand-subtle'
                          : 'bg-amber-50 border border-amber-100'
                      }`}>
                        <p className={`font-semibold inline-flex items-center gap-1 ${classDispute.refundIssued ? 'text-brand' : 'text-amber-700'}`}>
                          {classDispute.refundIssued
                            ? <><Check className="w-3.5 h-3.5" /> <RefundIssuedText dispute={classDispute} /></>
                            : t('dispute.noRefund')}
                        </p>
                        {classDispute.resolutionNotes && (
                          <p className="text-ink-700 mt-1">{classDispute.resolutionNotes}</p>
                        )}
                        {classDispute.refundIssued && !classDispute.redeemed && (
                          <Button fullWidth className="h-11 mt-2" disabled={busyId === `redeem-${classDispute.id}`}
                            onClick={() => handleRedeem(classDispute.id)}>
                            {busyId === `redeem-${classDispute.id}` ? t('client.credit.redeeming') : t('client.myBookings.redeemToCredit')}
                          </Button>
                        )}
                        {classDispute.refundIssued && classDispute.redeemed && (
                          <p className="text-brand font-semibold mt-2 inline-flex items-center gap-1">
                            <Check className="w-3.5 h-3.5" /> {t('client.myBookings.redeemedToCredit')}
                          </p>
                        )}
                      </div>
                    )}

                    {/* Over, paid for, and not cancelled — the same bar the
                        rating popup applies. Rating it is also what confirms
                        attendance, so a REGISTERED one still qualifies. */}
                    {(classRated != null || (isPast(classEnd(r)) && r.status !== 'CANCELLED'
                      && r.paymentConfirmationStatus === 'CONFIRMED')) && (
                      <CardRating
                        stars={classRated}
                        busy={busyKey === `rate-class-${r.id}`}
                        onRate={async (n, review, report) => {
                          if (await rateClass(r, n, review) && report) setDisputeClassReg(r)
                        }}
                        canReport
                        reported={!!classDispute}
                        onReport={() => setDisputeClassReg(r)}
                        prompt={t('client.myBookings.rateClass')}
                        canWriteReview={classReview.canWrite}
                        reviewTargetNote={reviewTargetNote(t, classReview.gym, classReview.coachName)}
                        // Two whole sentences rather than a name spliced into one:
                        // the "and <coach>" clause lands elsewhere in Arabic.
                        reviewSpentNote={r.coachName
                          ? t('client.myBookings.reviewSpentGymAndCoach', { name: r.coachName })
                          : t('client.myBookings.reviewSpentGym')}
                        unavailable={!!ratingsError}
                        onRetry={reloadRatings}
                      />
                    )}

                    <div className="flex gap-3 mt-2">
                      {r.status === 'REGISTERED' && isFuture(classStart(r)) && (
                        <button onClick={() => setCancelClassReg(r)}
                          className="text-xs text-red-600 font-semibold">
                          {t('client.myBookings.cancelRegistration')}
                        </button>
                      )}
                      {/* Only while the class is still unrated — once it is
                          rated the report offer lives on the rating strip. */}
                      {classRated == null && isPast(classEnd(r)) && !classDispute
                        && r.status !== 'CANCELLED' && !getClassDone().has(r.id) && (
                        <button onClick={() => setDisputeClassReg(r)}
                          className="text-xs text-red-600 font-semibold">
                          {t('rating.reportProblem')}
                        </button>
                      )}
                    </div>
                  </Card>
                )
              })}
            </div>
          )
        )}
      </div>

      <PromptModal open={disputeClassReg !== null} title={t('rating.reportClassProblem')}
        label={t('rating.whatWentWrongClass')}
        onCancel={() => setDisputeClassReg(null)}
        onConfirm={handleRaiseClassDispute} />

      <PromptModal open={disputeBookingId !== null} title={t('rating.reportProblem')}
        label={t('rating.whatWentWrong')} onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />

      {cancelBookingId !== null && (
        <Dialog alert label={t('client.myBookings.cancelBookingTitle')} onClose={() => setCancelBookingId(null)}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-2">{t('client.myBookings.cancelBookingTitle')}</p>
            <p className="text-sm text-ink-500 mb-3">{t('client.myBookings.cannotUndo')}</p>
            {(() => {
              const b = bookings.find(x => x.id === cancelBookingId)
              return b && isWithinPenaltyWindow(b.scheduledStart) ? (
                <div className="bg-amber-50 border border-amber-100 text-amber-700 text-xs
                                rounded-xl px-4 py-3 mb-3">
                  {t('client.myBookings.penaltyWarning')}
                </div>
              ) : null
            })()}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelBookingId(null)}>{t('client.myBookings.keepIt')}</Button>
              <Button fullWidth disabled={busyId === `cancel-${cancelBookingId}`}
                onClick={() => handleCancelBooking(cancelBookingId!)}
                className="!bg-danger-fill !border-danger-fill !text-white">
                {busyId === `cancel-${cancelBookingId}` ? t('coach.availability.cancelling') : t('client.myBookings.yesCancel')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {cancelClassReg && (
        <Dialog alert label={t('client.myBookings.cancelClassTitle')} onClose={() => setCancelClassReg(null)}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">{t('client.myBookings.cancelClassTitle')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {cancelClassReg.className} · {cancelClassReg.startTime} – {cancelClassReg.endTime}
            </p>
            {isWithinPenaltyWindow(classStart(cancelClassReg)) && (
              <div className="bg-amber-50 border border-amber-100 text-amber-700 text-xs
                              rounded-xl px-4 py-3 mb-3">
                {t('client.myBookings.penaltyWarning')}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelClassReg(null)}>{t('client.myBookings.keepIt')}</Button>
              <Button fullWidth disabled={busyId === `cancel-class-${cancelClassReg.id}`}
                onClick={handleCancelClass}
                className="!bg-danger-fill !border-danger-fill !text-white">
                {busyId === `cancel-class-${cancelClassReg.id}` ? t('coach.availability.cancelling') : t('client.myBookings.yesCancel')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
