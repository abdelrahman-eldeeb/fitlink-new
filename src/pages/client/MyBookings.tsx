import { useEffect, useState } from 'react'
import { Check, Clock, Dumbbell } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Button } from '../../components/Button'
import { CalendarIcon, UsersIcon } from '../../components/Icons'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { StarRating } from '../../components/StarRating'
import { RescheduleWidget } from '../../components/RescheduleWidget'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { schedulesApi } from '../../api/schedules'
import type { ClientClassRegistration } from '../../api/schedules'
import { disputesApi } from '../../api/admin'
import { ratingsApi } from '../../api/ratings'
import { workoutsApi } from '../../api/workouts'
import type {
  BookingResponse, DisputeResponse, WorkoutPlanResponse, ReviewEligibilityResponse,
} from '../../types'

// ── Helpers ───────────────────────────────────────────────────────────────────

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

function isPast(str: string)   { return new Date(str) < new Date() }
function isFuture(str: string) { return new Date(str) > new Date() }
function classEnd(r: ClientClassRegistration)   { return `${r.classDate}T${r.endTime}` }
function classStart(r: ClientClassRegistration) { return `${r.classDate}T${r.startTime}` }
// US-22a — mirrors the backend's CancellationWindow (2 hours), UX hint only.
function isWithinPenaltyWindow(str: string) {
  return new Date(str) < new Date(Date.now() + 2 * 60 * 60 * 1000)
}

const DONE_KEY        = 'fitlink_session_done'
const CLASS_DONE_KEY  = 'fitlink_class_done'
const CLASS_RATED_KEY = 'fitlink_client_rated_classes'

function getDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}
function getClassDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(CLASS_DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}
function markClassDone(id: number) {
  const s = getClassDone(); s.add(id)
  localStorage.setItem(CLASS_DONE_KEY, JSON.stringify([...s]))
}
function getClassRated(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(CLASS_RATED_KEY) ?? '[]')) }
  catch { return new Set() }
}
function isClassRated(id: number) { return getClassRated().has(id) }
function markClassRated(id: number) {
  const s = getClassRated(); s.add(id)
  localStorage.setItem(CLASS_RATED_KEY, JSON.stringify([...s]))
}

// ── Filter types ──────────────────────────────────────────────────────────────

type TypeTab   = 'sessions' | 'classes'
type StatusTab = 'upcoming' | 'pending' | 'completed'

// ── Component ─────────────────────────────────────────────────────────────────

export function ClientMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings]   = useState<BookingResponse[]>([])
  const [classRegs, setClassRegs] = useState<ClientClassRegistration[]>([])
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  const [classDisputes,   setClassDisputes]   = useState<Record<number, DisputeResponse>>({})
  const [sessionsLoading, setSessionsLoading] = useState(true)
  const [classesLoading, setClassesLoading]   = useState(true)
  const [busyId, setBusyId]       = useState<string | null>(null)
  const { showToast } = useToast()

  // Filter state
  const [typeTab,   setTypeTab]   = useState<TypeTab>('sessions')
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')

  // Modals
  const [promptClass,   setPromptClass]             = useState<ClientClassRegistration | null>(null)
  const [ratingClass,   setRatingClass]             = useState<ClientClassRegistration | null>(null)
  // One written review per coach and per gym — checked up front so the box is
  // hidden rather than the client's text being quietly dropped on submit.
  const [reviewEligibility, setReviewEligibility] = useState<ReviewEligibilityResponse | null>(null)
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

      const settled = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ id: b.id, dispute: d })))
      )
      const bMap: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') bMap[r.value.id] = r.value.dispute })
      setBookingDisputes(bMap)
    } finally { setSessionsLoading(false) }
  }

  async function loadClasses() {
    if (!profileId) return
    setClassesLoading(true)
    try {
      const regs = await schedulesApi.getClientRegistrations(profileId)
        .catch(() => [] as ClientClassRegistration[])
      setClassRegs(regs)

      const classSettled = await Promise.allSettled(
        regs.filter(r => r.status === 'REGISTERED')
          .map(r => disputesApi.getByClassRegId(r.id).then(d => ({ id: r.id, dispute: d })))
      )
      const cMap: Record<number, DisputeResponse> = {}
      classSettled.forEach(r => { if (r.status === 'fulfilled') cMap[r.value.id] = r.value.dispute })
      setClassDisputes(cMap)

      // Class popup: fires when a class has ended and hasn't been acknowledged
      // (the session equivalent now lives at the layout level, see
      // usePostSessionPrompt, so it stays visible across every page)
      const classDone = getClassDone()
      const needsClassPrompt = regs.find(
        r => r.status === 'REGISTERED' && isPast(classEnd(r)) && !classDone.has(r.id)
      )
      setPromptClass(needsClassPrompt ?? null)

      // Rating is a separate, independently-triggered step — not chained
      // directly onto confirming attendance — so it can also catch a class
      // whose attendance was confirmed in an earlier visit but never rated.
      if (!needsClassPrompt) {
        const needsClassRating = regs.find(r => r.status === 'ATTENDED' && !isClassRated(r.id))
        setRatingClass(needsClassRating ?? null)
      }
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
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && isFuture(b.scheduledStart)
    } else if (statusTab === 'pending') {
      // Ongoing (started but not ended), past-but-unfinalized, or awaiting admin review
      return awaitingReview || (b.status === 'CONFIRMED' && isPast(b.scheduledStart) && !disputeResolved)
    } else {
      // A resolved dispute (refund or not) always counts as completed
      return !awaitingReview && (
        b.status === 'COMPLETED' ||
        b.status === 'CANCELLED' ||
        disputeResolved ||
        (b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && getDone().has(b.id))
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
      // Ongoing (started but not ended), or awaiting admin review
      return awaitingReview || (r.status === 'REGISTERED' && isPast(classStart(r)) && isFuture(classEnd(r)))
    } else {
      // Completed: class has fully ended OR was cancelled, or a resolved dispute (refund or not)
      return !awaitingReview && (r.status === 'CANCELLED' || disputeResolved || (isPast(classEnd(r)) && getClassDone().has(r.id)))
    }
  })

  // ── Actions ────────────────────────────────────────────────────────────────

  async function handleCancelBooking(bookingId: number) {
    setBusyId(`cancel-${bookingId}`)
    try {
      await bookingsApi.cancel(bookingId)
      setCancelBookingId(null); showToast('Booking cancelled')
      await load()
    } catch (e: any) { showToast(e?.message || 'Could not cancel.', 'error') }
    finally { setBusyId(null) }
  }

  async function handleCancelClass() {
    if (!cancelClassReg || !profileId) return
    setBusyId(`cancel-class-${cancelClassReg.id}`)
    try {
      await schedulesApi.cancelRegistration(cancelClassReg.classScheduleId, profileId)
      setCancelClassReg(null); showToast('Registration cancelled')
      await load()
    } catch (e: any) { showToast(e?.message || 'Could not cancel.', 'error') }
    finally { setBusyId(null) }
  }

  async function handleRaiseClassDispute(reason: string) {
    if (!user || !disputeClassReg) return
    const reg = disputeClassReg
    setDisputeClassReg(null)
    markClassDone(reg.id)
    setPromptClass(null)
    try {
      await disputesApi.raise({ classRegistrationId: reg.id, raisedByUserId: user.id, reason })
      showToast('Issue reported')
      await load()
    } catch { showToast('Could not submit issue.', 'error') }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported'); await load()
    } catch { showToast('Could not submit issue.', 'error') }
  }

  async function handleRedeem(disputeId: number) {
    setBusyId(`redeem-${disputeId}`)
    try {
      await disputesApi.redeem(disputeId)
      showToast('Refund added to My Credit')
      await load()
    } catch (e: any) { showToast(e?.message || 'Could not redeem refund.', 'error') }
    finally { setBusyId(null) }
  }

  async function handleMarkClassDone() {
    if (!promptClass || !profileId) return
    const cls = promptClass
    setPromptClass(null)
    try {
      await ratingsApi.markClassAttended(cls.classScheduleId, profileId)
    } catch { /* already attended or otherwise non-fatal — still let them rate */ }
    markClassDone(cls.id)
    // Rating is a separate step (see load()'s independent ATTENDED-but-unrated
    // detection) rather than chained directly here — reload lets it pick it up.
    await load()
  }

  // Refreshed each time the popup targets a different class, since the answer
  // depends on which gym and coach that class belongs to.
  useEffect(() => {
    if (!ratingClass || !profileId) { setReviewEligibility(null); return }
    ratingsApi.reviewEligibility(profileId, {
      coachProfileId: ratingClass.coachProfileId ?? undefined,
      gymId: ratingClass.gymId ?? undefined,
    }).then(setReviewEligibility).catch(() => setReviewEligibility(null))
  }, [ratingClass, profileId])

  async function handleSubmitGymRating(stars: number, reviewText: string) {
    if (!ratingClass || !profileId) return
    setBusyId(`rate-class-${ratingClass.id}`)
    try {
      await ratingsApi.submitGymRating(ratingClass.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markClassRated(ratingClass.id)
      showToast('Rating submitted')
      setRatingClass(null)
    } catch (e: any) { showToast(e?.message || 'Could not submit rating.', 'error') }
    finally { setBusyId(null) }
  }

  /** A low rating (1-3 stars) can also flag the class for admin review. */
  async function handleSubmitGymRatingAndReport(stars: number, reviewText: string) {
    if (!ratingClass || !profileId) return
    const cls = ratingClass
    setBusyId(`rate-class-${cls.id}`)
    try {
      await ratingsApi.submitGymRating(cls.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markClassRated(cls.id)
      setRatingClass(null)
      setDisputeClassReg(cls)
    } catch (e: any) { showToast(e?.message || 'Could not submit rating.', 'error') }
    finally { setBusyId(null) }
  }

  function handleSkipGymRating() {
    if (ratingClass) markClassRated(ratingClass.id)
    setRatingClass(null)
  }

  // ── Render ─────────────────────────────────────────────────────────────────

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5 pb-6">

        {/* Type toggle: Sessions | Classes */}
        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
          {(['sessions', 'classes'] as TypeTab[]).map(t => (
            <button key={t} onClick={() => setTypeTab(t)}
              className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                typeTab === t ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500'
              }`}>
              {t === 'sessions' ? 'Sessions' : 'Classes'}
            </button>
          ))}
        </div>

        {/* Status toggle: Upcoming | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-teal-600 text-white border-teal-600'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {s === 'upcoming' ? 'Upcoming' : s === 'pending' ? 'Pending' : 'Completed'}
            </button>
          ))}
        </div>

        {(typeTab === 'sessions' ? sessionsLoading : classesLoading) ? <SkeletonList rows={3} /> : typeTab === 'sessions' ? (
          filteredSessions.length === 0 ? (
            <EmptyState
              icon={<CalendarIcon active size={28} />}
              title={statusTab === 'upcoming' ? 'No upcoming sessions' : statusTab === 'pending' ? 'No pending sessions' : 'No completed sessions'}
              description={statusTab === 'upcoming' ? 'Book a coach to get started.' : statusTab === 'pending' ? 'Sessions awaiting review will appear here.' : ''}
              action={statusTab === 'upcoming' ? { label: 'Find a coach', to: '/client/explore' } : undefined}
            />
          ) : (
            <div className="space-y-3">
              {filteredSessions.map(b => {
                const dispute = bookingDisputes[b.id]
                const past    = isPast(b.scheduledEnd)
                const future  = isFuture(b.scheduledStart)
                const done    = getDone()
                const finalized = b.status !== 'CONFIRMED' || done.has(b.id)
                return (
                  <Card key={b.id}>
                    <div className="flex justify-between items-start mb-1">
                      <p className="font-semibold text-ink-900">
                        {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })}
                      </p>
                      {dispute && dispute.status === 'OPEN'
                        ? <Badge tone="amber">Awaiting Admin Review</Badge>
                        : <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                      }
                    </div>
                    <p className="text-sm text-ink-500">
                      {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {' – '}
                      {new Date(b.scheduledEnd).toLocaleTimeString(undefined, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {/* deliveryMode is the slot's own flag. sessionType alone
                          was wrong: only the legacy value is 'IN_PERSON', so an
                          INDIVIDUAL session was being labelled Online. */}
                      {' · '}{(b.deliveryMode
                        ? b.deliveryMode === 'ONLINE'
                        : b.sessionType.includes('ONLINE')) ? 'Online' : 'In Person'}
                    </p>
                    <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(b.price)}</p>
                    <Link to={`/client/coach/${b.coachProfileId}`} className="text-xs text-ink-500 font-medium mt-1 inline-block">
                      View coach profile →
                    </Link>
                    <button onClick={() => toggleWorkoutPlan(b.id)}
                      className="text-xs text-teal-700 font-semibold mt-1 flex items-center gap-1">
                      <Dumbbell className="w-3.5 h-3.5" />
                      {expandedPlanId === b.id ? 'Hide workout plan ↑' : 'View workout plan →'}
                    </button>
                    {expandedPlanId === b.id && (
                      <div className="mt-2 pt-2 border-t border-ink-100">
                        {planByBooking[b.id] === undefined ? (
                          <p className="text-xs text-ink-500">Loading…</p>
                        ) : planByBooking[b.id] === null ? (
                          <p className="text-xs text-ink-500">Your coach hasn't assigned a plan for this session yet.</p>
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
                          ? 'bg-teal-50 border border-teal-100'
                          : 'bg-amber-50 border border-amber-100'
                      }`}>
                        <p className={`font-semibold inline-flex items-center gap-1 ${
                          dispute.refundIssued ? 'text-teal-700' : 'text-amber-700'
                        }`}>
                          Admin: {dispute.refundIssued ? <><Check className="w-3.5 h-3.5" /> Refund issued</> : 'No refund'}
                        </p>
                        {dispute.resolutionNotes && (
                          <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                        )}
                        {dispute.refundIssued && !dispute.redeemed && (
                          <Button fullWidth className="h-11 mt-2" disabled={busyId === `redeem-${dispute.id}`}
                            onClick={() => handleRedeem(dispute.id)}>
                            {busyId === `redeem-${dispute.id}` ? 'Redeeming…' : 'Redeem to My Credit'}
                          </Button>
                        )}
                        {dispute.refundIssued && dispute.redeemed && (
                          <p className="text-teal-700 font-semibold mt-2 inline-flex items-center gap-1">
                            <Check className="w-3.5 h-3.5" /> Redeemed to My Credit
                          </p>
                        )}
                      </div>
                    )}
                    {dispute && !dispute.resolvedAt && (
                      <p className="text-xs text-amber-600 font-medium mt-2 inline-flex items-center gap-1">
                        <Clock className="w-3.5 h-3.5" /> Under review
                      </p>
                    )}

                    {!finalized && (
                      <div className="flex gap-3 mt-2">
                        {future && (
                          <button onClick={() => setCancelBookingId(b.id)}
                            className="text-xs text-red-600 font-semibold">
                            Cancel
                          </button>
                        )}
                        {past && !dispute && (
                          <button onClick={() => setDisputeBookingId(b.id)}
                            className="text-xs text-red-600 font-semibold">
                            Report a problem
                          </button>
                        )}
                      </div>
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
              title={statusTab === 'upcoming' ? 'No upcoming classes' : statusTab === 'pending' ? 'No ongoing classes' : 'No completed classes'}
              description={statusTab === 'upcoming' ? 'Register for a gym class to get started.' : ''}
              action={statusTab === 'upcoming' ? { label: 'Browse gyms', to: '/client/explore?tab=gyms' } : undefined}
            />
          ) : (
            <div className="space-y-3">
              {filteredClasses.map(r => {
                const classDispute = classDisputes[r.id]
                return (
                  <Card key={r.id}>
                    <div className="flex justify-between items-start mb-1">
                      <p className="font-semibold text-ink-900">{r.className}</p>
                      {classDispute && !classDispute.resolvedAt
                        ? <Badge tone="amber">Awaiting Admin Review</Badge>
                        : <Badge tone={r.status === 'REGISTERED' ? 'teal' : 'amber'}>{r.status}</Badge>
                      }
                    </div>
                    <p className="text-sm text-ink-500">
                      {new Date(r.classDate).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                      {' · '}{r.startTime} – {r.endTime}
                    </p>
                    <p className="text-xs text-ink-400 mt-0.5">{r.gymName}</p>

                    {classDispute?.resolvedAt && (
                      <div className={`mt-2 rounded-xl p-3 text-xs ${
                        classDispute.refundIssued
                          ? 'bg-teal-50 border border-teal-100'
                          : 'bg-amber-50 border border-amber-100'
                      }`}>
                        <p className={`font-semibold inline-flex items-center gap-1 ${classDispute.refundIssued ? 'text-teal-700' : 'text-amber-700'}`}>
                          Admin: {classDispute.refundIssued ? <><Check className="w-3.5 h-3.5" /> Refund issued</> : 'No refund'}
                        </p>
                        {classDispute.resolutionNotes && (
                          <p className="text-ink-700 mt-1">{classDispute.resolutionNotes}</p>
                        )}
                        {classDispute.refundIssued && !classDispute.redeemed && (
                          <Button fullWidth className="h-11 mt-2" disabled={busyId === `redeem-${classDispute.id}`}
                            onClick={() => handleRedeem(classDispute.id)}>
                            {busyId === `redeem-${classDispute.id}` ? 'Redeeming…' : 'Redeem to My Credit'}
                          </Button>
                        )}
                        {classDispute.refundIssued && classDispute.redeemed && (
                          <p className="text-teal-700 font-semibold mt-2 inline-flex items-center gap-1">
                            <Check className="w-3.5 h-3.5" /> Redeemed to My Credit
                          </p>
                        )}
                      </div>
                    )}

                    <div className="flex gap-3 mt-2">
                      {r.status === 'REGISTERED' && isFuture(classStart(r)) && (
                        <button onClick={() => setCancelClassReg(r)}
                          className="text-xs text-red-600 font-semibold">
                          Cancel registration
                        </button>
                      )}
                      {isPast(classEnd(r)) && !classDispute && r.status !== 'CANCELLED' && !getClassDone().has(r.id) && (
                        <button onClick={() => setDisputeClassReg(r)}
                          className="text-xs text-red-600 font-semibold">
                          Report a problem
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

      {/* "How was your class?" popup — fires after class ends */}
      {promptClass && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How was your class?</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {promptClass.className} · {promptClass.gymName}
            </p>
            <div className="space-y-3">
              <Button fullWidth onClick={handleMarkClassDone}>
                <span className="inline-flex items-center justify-center gap-1.5">
                  <Check className="w-4 h-4" /> Done
                </span>
              </Button>
              <button className="w-full text-xs text-ink-500 py-2"
                onClick={() => setPromptClass(null)}>
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      {/* US-13b — gym rating step, shown after confirming class attendance */}
      {ratingClass && (
        <GymRatingPopup
          busy={busyId === `rate-class-${ratingClass.id}`}
          coachName={ratingClass.coachName}
          canReviewCoach={reviewEligibility?.canReviewCoach ?? true}
          canReviewGym={reviewEligibility?.canReviewGym ?? true}
          onSubmit={handleSubmitGymRating}
          onSubmitAndReport={handleSubmitGymRatingAndReport}
          onSkip={handleSkipGymRating}
        />
      )}

      <PromptModal open={disputeClassReg !== null} title="Report a class problem"
        label="What went wrong with this class?"
        onCancel={() => setDisputeClassReg(null)}
        onConfirm={handleRaiseClassDispute} />

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />

      {cancelBookingId !== null && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-2">Cancel this booking?</p>
            <p className="text-sm text-ink-500 mb-3">This cannot be undone.</p>
            {(() => {
              const b = bookings.find(x => x.id === cancelBookingId)
              return b && isWithinPenaltyWindow(b.scheduledStart) ? (
                <div className="bg-amber-50 border border-amber-100 text-amber-700 text-xs
                                rounded-xl px-4 py-3 mb-3">
                  Cancelling within 2 hours of the start time incurs a 50% penalty fee.
                </div>
              ) : null
            })()}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelBookingId(null)}>Keep it</Button>
              <Button fullWidth disabled={busyId === `cancel-${cancelBookingId}`}
                onClick={() => handleCancelBooking(cancelBookingId!)}
                className="!bg-red-500 !border-red-500">
                {busyId === `cancel-${cancelBookingId}` ? 'Cancelling…' : 'Yes, cancel'}
              </Button>
            </div>
          </div>
        </div>
      )}

      {cancelClassReg && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Cancel class registration?</p>
            <p className="text-sm text-ink-500 mb-3">
              {cancelClassReg.className} · {cancelClassReg.startTime} – {cancelClassReg.endTime}
            </p>
            {isWithinPenaltyWindow(classStart(cancelClassReg)) && (
              <div className="bg-amber-50 border border-amber-100 text-amber-700 text-xs
                              rounded-xl px-4 py-3 mb-3">
                Cancelling within 2 hours of the start time incurs a 50% penalty fee.
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelClassReg(null)}>Keep it</Button>
              <Button fullWidth disabled={busyId === `cancel-class-${cancelClassReg.id}`}
                onClick={handleCancelClass}
                className="!bg-red-500 !border-red-500">
                {busyId === `cancel-class-${cancelClassReg.id}` ? 'Cancelling…' : 'Yes, cancel'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

// A rating of 3 stars or below also offers a chance to report a problem —
// mirrors the coach rating popup's low-rating threshold.
const LOW_RATING_THRESHOLD = 3

function GymRatingPopup({
  busy, coachName, canReviewCoach, canReviewGym,
  onSubmit, onSubmitAndReport, onSkip,
}: {
  busy: boolean
  coachName: string | null
  canReviewCoach: boolean
  canReviewGym: boolean
  onSubmit: (stars: number, reviewText: string) => void
  onSubmitAndReport: (stars: number, reviewText: string) => void
  onSkip: () => void
}) {
  const [stars, setStars] = useState(0)
  const [reviewText, setReviewText] = useState('')
  const isLowRating = stars > 0 && stars <= LOW_RATING_THRESHOLD

  // A written review is capped at one per gym and one per coach, independently.
  // The box stays as long as at least one side can still take it; the note says
  // where it will land so a half-eligible review isn't misread as covering both.
  const coachApplies = coachName != null && canReviewCoach
  const canWriteReview = canReviewGym || coachApplies
  const reviewTarget = canReviewGym && coachApplies ? `the gym and ${coachName}`
    : canReviewGym ? 'the gym'
    : coachApplies ? coachName
    : null

  return (
    <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-white rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">
          {coachName ? 'Rate this class' : 'Rate this gym'}
        </p>
        <p className="text-sm text-ink-500 text-center mb-4">
          How was your class? Your feedback helps other clients choose.
        </p>
        {/* The one star value is recorded against both the gym and the coach who
            ran the class, so say so rather than letting it look gym-only. */}
        {coachName && (
          <p className="text-xs text-ink-500 text-center mb-4">
            This rates the gym and <span className="font-medium text-ink-700">{coachName}</span>,
            who ran the class.
          </p>
        )}
        <div className="flex justify-center mb-4">
          <StarRating value={stars} onChange={setStars} size={32} />
        </div>
        {canWriteReview ? (
          <>
            <textarea
              value={reviewText}
              onChange={e => setReviewText(e.target.value)}
              placeholder="Optional written review…"
              rows={3}
              className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                         focus:border-teal-500 mb-1 resize-none"
            />
            <p className="text-xs text-ink-500 mb-4">Your review will be posted for {reviewTarget}.</p>
          </>
        ) : (
          <p className="text-xs text-ink-500 mb-4 text-center">
            You've already reviewed this gym{coachName ? ` and ${coachName}` : ''}, so your
            stars are recorded without a new written review.
          </p>
        )}
        <div className="space-y-3">
          <Button fullWidth loading={busy} disabled={stars === 0} onClick={() => onSubmit(stars, reviewText)}>
            {busy ? 'Submitting…' : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> Submit rating
              </span>
            )}
          </Button>
          {isLowRating && (
            <Button fullWidth variant="outline" disabled={busy}
              onClick={() => onSubmitAndReport(stars, reviewText)}>
              Submit and report an issue
            </Button>
          )}
          <button className="w-full text-xs text-ink-500 py-2" onClick={onSkip}>
            Skip
          </button>
        </div>
      </div>
    </div>
  )
}
