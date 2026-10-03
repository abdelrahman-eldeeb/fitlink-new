import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { CalendarDays, Check, Clock, Dumbbell, MapPin, Monitor, Tag, User, Users } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { ClientWaitlist } from './Waitlist'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { BookingCard, BookingCardHeader, CardAction, CardActions, DetailRow } from '../../components/BookingCard'
import { RefundIssuedText } from '../../components/RefundIssuedText'
import { Badge, StatusBadge } from '../../components/Badge'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import { isCompletedBooking, isUpcomingBooking } from '../../lib/bookingLifecycle'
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
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import type { ClientClassRegistration } from '../../api/schedules'
import { disputesApi } from '../../api/admin'
import { rescheduleApi } from '../../api/reschedule'
import { workoutsApi } from '../../api/workouts'
import type {
  BookingResponse, CoachProfileResponse, DisputeResponse, GymResponse, MyRatingsResponse, RescheduleRequestResponse,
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

type TypeTab   = 'sessions' | 'classes' | 'waitlist'
type StatusTab = 'upcoming' | 'completed'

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
  // ?tab=waitlist — where the old /client/waitlist address now lands.
  const [searchParams] = useSearchParams()
  const [typeTab,   setTypeTab]   = useState<TypeTab>(searchParams.get('tab') === 'waitlist' ? 'waitlist' : 'sessions')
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

  /* The cards' pictures and the coach's specialty aren't on a booking or a
     class place, so each coach and gym is looked up once, through the same
     public profile reads Explore uses. A failed lookup (a coach no longer on
     FitLink) just leaves the card on its fallback picture. */
  const [coachById, setCoachById] = useState<Record<number, CoachProfileResponse | null>>({})
  const [gymById, setGymById] = useState<Record<number, GymResponse | null>>({})

  async function loadCoaches(ids: number[]) {
    const missing = [...new Set(ids)].filter(id => !(id in coachById))
    if (missing.length === 0) return
    const found = await Promise.all(missing.map(id => coachesApi.getById(id).catch(() => null)))
    setCoachById(prev => ({ ...prev, ...Object.fromEntries(missing.map((id, i) => [id, found[i]])) }))
  }
  async function loadGyms(ids: number[]) {
    const missing = [...new Set(ids)].filter(id => !(id in gymById))
    if (missing.length === 0) return
    const found = await Promise.all(missing.map(id => gymsApi.getById(id).catch(() => null)))
    setGymById(prev => ({ ...prev, ...Object.fromEntries(missing.map((id, i) => [id, found[i]])) }))
  }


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
      void loadCoaches(list.map(b => b.coachProfileId))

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
      void loadGyms(regs.map(r => r.gymId))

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

  /* Sessions split on the server's lifecycleStatus (owner decision
     2026-09-23): Upcoming holds UPCOMING, ACTIVE and ATTENDED — a session the
     client checked in to stays here until the coach marks it completed —
     and Completed holds COMPLETED. Cancelled and no-show bookings are never
     sent. A reschedule waiting on the coach stays in Upcoming with its note
     below; an open report still has its own page (client/Reports.tsx). */
  const filteredSessions = bookings.filter(b =>
    statusTab === 'completed' ? isCompletedBooking(b)
      : statusTab === 'upcoming' ? isUpcomingBooking(b)
      : false)

  /* Classes follow the same lifecycle as sessions (owner, 2026-09-24): a
     place is Upcoming while UPCOMING, ACTIVE or ATTENDED, and Completed once
     its coach marks it — not when the class ends. Cancelled and no-show places
     are never sent. */
  const filteredClasses = classRegs.filter(r =>
    statusTab === 'completed' ? r.lifecycleStatus === 'COMPLETED'
      : r.lifecycleStatus === 'UPCOMING' || r.lifecycleStatus === 'ACTIVE' || r.lifecycleStatus === 'ATTENDED')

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
      await disputesApi.raise({ classRegistrationId: reg.id, reason })
      showToast(t('rating.issueReported'))
      await load()
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    try {
      await disputesApi.raise({ bookingId: id, reason })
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

        {/* Type toggle: Sessions | Classes | Waitlist */}
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
          {/* `tab`, not `t` — the loop variable used to shadow the translator. */}
          {(['sessions', 'classes', 'waitlist'] as TypeTab[]).map(tab => (
            <button key={tab} onClick={() => setTypeTab(tab)}
              className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                typeTab === tab ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-700'
              }`}>
              {t(tab === 'sessions' ? 'nav.sessions' : tab === 'classes' ? 'nav.classes' : 'client.profile.waitlist.title')}
            </button>
          ))}
        </div>

        {/* Status toggle: Upcoming | Completed — the waitlist has its own
            Offers / Waiting split, so it goes without. */}
        {typeTab !== 'waitlist' && <div className="flex gap-2 mb-4">
          {(['upcoming', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`bookings.tab.${s}`)}
            </button>
          ))}
        </div>}

        {typeTab === 'waitlist' ? <ClientWaitlist embedded /> : (typeTab === 'sessions' ? sessionsLoading : classesLoading) ? <SkeletonList rows={3} /> : typeTab === 'sessions' ? (
          filteredSessions.length === 0 ? (
            <EmptyState
              icon={<CalendarIcon active size={28} />}
              title={t(`coach.bookings.empty.${statusTab}`)}
              description={statusTab === 'upcoming' ? t('client.myBookings.emptyUpcoming') : ''}
              action={statusTab === 'upcoming' ? { label: t('client.home.findCoach'), to: '/client/explore' } : undefined}
            />
          ) : (
            <div className="space-y-3">
              {filteredSessions.map(b => {
                const dispute = bookingDisputes[b.id]
                const past    = isPast(b.scheduledEnd)
                const done    = getSessionDone()
                const finalized = b.status !== 'CONFIRMED' || done.has(b.id)
                const rated   = myRatings.sessionStars[b.id] ?? null
                const coach   = coachById[b.coachProfileId] ?? null
                const online  = b.deliveryMode
                  ? b.deliveryMode === 'ONLINE'
                  : b.sessionType.includes('ONLINE')
                return (
                  <BookingCard key={b.id}>
                    <BookingCardHeader
                      name={b.coachFullName ?? coach?.fullName ?? ''}
                      image={coach?.photoImage}
                      title={b.coachFullName ?? coach?.fullName ?? t('client.home.yourCoach')}
                      subtitle={coach?.specialtyNames[0]}
                      fallbackIcon={<User className="w-6 h-6" />}
                      status={dispute && dispute.status === 'OPEN'
                        ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                        : <BookingStatusBadge status={b.lifecycleStatus} />}
                    />

                    <div className="mt-4 space-y-3">
                      <DetailRow icon={<CalendarDays className="w-5 h-5" />}>
                        <p className="font-bold text-ink-900 text-[17px] leading-tight">
                          {fmt.date(b.scheduledStart, { weekday: 'short', month: 'short', day: 'numeric' })}
                        </p>
                        <p className="text-sm text-ink-500 mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-1">
                          <span>
                            {fmt.time(b.scheduledStart, { hour: '2-digit', minute: '2-digit' })}
                            {' – '}
                            {fmt.time(b.scheduledEnd, { hour: '2-digit', minute: '2-digit' })}
                          </span>
                          <span className="w-px h-4 bg-ink-100" aria-hidden />
                          {/* deliveryMode is the slot's own flag. sessionType alone
                              was wrong: only the legacy value is 'IN_PERSON', so an
                              INDIVIDUAL session was being labelled Online. */}
                          <span className="inline-flex items-center gap-1">
                            {online
                              ? <><Monitor className="w-4 h-4" aria-hidden /> {t('deliveryMode.online')}</>
                              : <><MapPin className="w-4 h-4" aria-hidden /> {t('deliveryMode.inPerson')}</>}
                          </span>
                        </p>
                        {/* An in-person session with an affiliated coach happens on
                            their gym's floor, so the gym is part of what was booked.
                            Online sessions have no venue, and an independent coach
                            has no gym — neither gets a link. */}
                        {b.coachGymId && !online && (
                          <Link to={`/client/gym/${b.coachGymId}`}
                            className="text-sm text-brand font-medium mt-1 inline-block">
                            {b.coachGymName ?? t('client.myBookings.viewGymProfile').replace(/\s*[→←]\s*$/, '')}
                          </Link>
                        )}
                      </DetailRow>
                      {/* A package or membership session costs nothing at the
                          door — "EGP 0.00" would read as a free session. */}
                      {(b.clientPackageId != null || b.clientMembershipId != null || Number(b.price) > 0) && (
                        <DetailRow icon={<Tag className="w-5 h-5" />}>
                          <p className="text-sm font-semibold text-brand">
                            {b.clientPackageId != null ? t('client.myBookings.includedInPackage')
                              : b.clientMembershipId != null ? t('client.myBookings.includedInMembership')
                              : fmt.egp(Number(b.price))}
                          </p>
                        </DetailRow>
                      )}
                    </div>

                    <CardActions>
                      <CardAction to={`/client/coach/${b.coachProfileId}`}
                        icon={<User className="w-[18px] h-[18px]" />} label={t('client.myBookings.viewCoachProfile')} />
                      <CardAction onClick={() => toggleWorkoutPlan(b.id)} expanded={expandedPlanId === b.id}
                        icon={<Dumbbell className="w-[18px] h-[18px]" />}
                        label={t(expandedPlanId === b.id ? 'client.myBookings.hidePlan' : 'client.myBookings.viewPlan')} />
                    </CardActions>
                    {expandedPlanId === b.id && (
                      <div className="mb-2 pt-2 border-t border-ink-100">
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
                        starSize={24}
                        roomy
                        canWriteReview={!myRatings.reviewedCoachIds.includes(b.coachProfileId)}
                        reviewSpentNote={t('client.myBookings.reviewSpentCoach')}
                        unavailable={!!ratingsError}
                        onRetry={reloadRatings}
                      />
                    )}

                    {!finalized && (
                      <div className="flex gap-4 mt-2">
                        {b.lifecycleStatus === 'UPCOMING' && (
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
                    {b.lifecycleStatus === 'UPCOMING' && profileId && (
                      <RescheduleWidget booking={b} myRole="CLIENT" myProfileId={profileId} onChanged={load} />
                    )}
                  </BookingCard>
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
                  <BookingCard key={r.id}>
                    {/* A class has no picture of its own; its gym's cover is the
                        closest real one. */}
                    <BookingCardHeader
                      name={r.className}
                      image={gymById[r.gymId]?.coverImage}
                      title={r.className}
                      subtitle={r.coachName ? t('client.home.withCoach', { name: r.coachName }) : undefined}
                      fallbackIcon={<Users className="w-6 h-6" />}
                      status={classDispute && !classDispute.resolvedAt
                        ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                        : <BookingStatusBadge status={r.lifecycleStatus} />}
                    />

                    <div className="mt-4 space-y-3">
                      <DetailRow icon={<CalendarDays className="w-5 h-5" />}>
                        <p className="font-bold text-ink-900 text-[17px] leading-tight">
                          {fmt.date(r.classDate, { weekday: 'short', month: 'short', day: 'numeric' })}
                        </p>
                        <p className="text-sm text-ink-500 mt-1">
                          {fmt.time(classStart(r), { hour: '2-digit', minute: '2-digit' })}
                          {' – '}
                          {fmt.time(classEnd(r), { hour: '2-digit', minute: '2-digit' })}
                        </p>
                      </DetailRow>
                      <DetailRow icon={<MapPin className="w-5 h-5" />}>
                        <p className="text-sm text-ink-900">{r.gymName}</p>
                      </DetailRow>
                    </div>

                    {/* On every tab, not just upcoming — a client looking back at
                        a class they took still wants the gym behind it. */}
                    <CardActions>
                      <CardAction to={`/client/gym/${r.gymId}`}
                        icon={<MapPin className="w-5 h-5" />} label={t('client.myBookings.viewGymProfile')} />
                    </CardActions>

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

                    {/* Completed by the coach and paid for — the same bar a
                        session's rating has, and the rating popup's. */}
                    {(classRated != null || (r.lifecycleStatus === 'COMPLETED'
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
                        starSize={24}
                        roomy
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
                      {r.lifecycleStatus === 'UPCOMING' && (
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
                  </BookingCard>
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
