import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../components/Toast'
import { bookingsApi } from '../api/bookings'
import { disputesApi } from '../api/admin'
import { ratingsApi } from '../api/ratings'
import { packagesApi } from '../api/packages'
import { schedulesApi, type ClientClassRegistration } from '../api/schedules'
import { membershipsApi } from '../api/memberships'
import type {
  BookingResponse, ClientMembershipResponse, ClientPackageResponse, MyRatingsResponse,
  ReviewEligibilityResponse,
} from '../types'
import {
  CLASS_DONE_KEY, CLASS_RATED_KEY, MEMBERSHIP_RATED_KEY, PACKAGE_RATED_KEY, SESSION_RATED_KEY,
  getDone, markDone, muteRatingPrompts, packageHasEnded, ratingPromptsMuted,
} from '../lib/rating'

function isPast(str: string) { return new Date(str) < new Date() }
function classEnd(r: ClientClassRegistration) { return `${r.classDate}T${r.endTime}` }

// US-13a — the "rated" sets are separate from doneKey: a client's booking
// counts as "done" the moment they acknowledge the popup (mark complete /
// report an issue / even an in-person session they can't act on yet), but it
// isn't "rated" until they actually submit or skip a rating. An in-person
// session completed by the COACH never runs through this client's
// handleComplete at all, so rating eligibility has to be tracked and checked
// independently of the completion popup.
//
// They live in lib/rating.ts because My Bookings and the card-level stars read
// and write the same sets — answering in one place has to settle it in the
// other. The keys hold ids only; the star values come from the server's
// my-ratings map below.
function isRated(id: number) { return getDone(SESSION_RATED_KEY).has(id) }
function markRated(id: number) { markDone(SESSION_RATED_KEY, id) }
function isPackageRated(id: number) { return getDone(PACKAGE_RATED_KEY).has(id) }
function markPackageRated(id: number) { markDone(PACKAGE_RATED_KEY, id) }
function isClassRated(id: number) { return getDone(CLASS_RATED_KEY).has(id) }
function markClassRated(id: number) { markDone(CLASS_RATED_KEY, id) }
function markClassDone(id: number) { markDone(CLASS_DONE_KEY, id) }
function isMembershipRated(id: number) { return getDone(MEMBERSHIP_RATED_KEY).has(id) }
function markMembershipRated(id: number) { markDone(MEMBERSHIP_RATED_KEY, id) }

const NO_RATINGS: MyRatingsResponse = {
  sessionStars: {}, classStars: {}, packageStars: {}, membershipStars: {},
  reviewedCoachIds: [], reviewedGymIds: [],
}

/**
 * "How did your session go?" prompt for a session that ended but hasn't
 * been marked completed or disputed yet. Lives at the layout level (not a
 * specific page) so it stays visible across navigation until the coach/
 * client presses one of its buttons - not just while they happen to be on
 * Home or My Bookings. Keyed to the same localStorage "done" set each
 * role's My Bookings page already uses for its own card-level actions, so
 * acknowledging it here won't leave a stale "Report a problem" available
 * there, and vice versa.
 */
export function usePostSessionPrompt(
  profileId: number | null,
  doneKey: string,
  listBookings: (profileId: number) => Promise<BookingResponse[]>,
  role: 'CLIENT' | 'COACH' = 'COACH',
) {
  const { user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const [promptBooking, setPromptBooking] = useState<BookingResponse | null>(null)
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)
  const [ratingBooking, setRatingBooking] = useState<BookingResponse | null>(null)
  const [ratingPackage, setRatingPackage] = useState<ClientPackageResponse | null>(null)
  const [classRegs, setClassRegs] = useState<ClientClassRegistration[]>([])
  const [ratingClass, setRatingClass] = useState<ClientClassRegistration | null>(null)
  const [disputeClassReg, setDisputeClassReg] = useState<ClientClassRegistration | null>(null)
  const [reviewEligibility, setReviewEligibility] = useState<ReviewEligibilityResponse | null>(null)
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [ratingMembership, setRatingMembership] = useState<ClientMembershipResponse | null>(null)
  /* What the server says this client has already rated. The localStorage sets
     above can't answer for another device, and they can't see a rating given
     from a card in a tab this hook never re-mounted in. */
  const [rated, setRated] = useState<MyRatingsResponse>(NO_RATINGS)
  /* "Don't remind me again" — read once into state so pressing it re-runs the
     queue effect and closes what's on screen, rather than waiting for the next
     thing to happen to notice localStorage changed. */
  const [muted, setMuted] = useState(ratingPromptsMuted)
  const [busyId, setBusyId] = useState<string | null>(null)
  /* Bumped whenever a prompt is answered or skipped. The queue below is derived
     from the fetched lists plus the localStorage "rated" sets, and those sets
     aren't React state — without this the next prompt in line would sit hidden
     until something happened to refetch. */
  const [settled, setSettled] = useState(0)
  const advanceQueue = () => setSettled((n) => n + 1)
  const { showToast } = useToast()

  function reload() {
    if (!profileId) return
    listBookings(profileId).then(setBookings).catch(() => {})
    if (role === 'CLIENT') {
      packagesApi.listForClient(profileId).then(setPackages).catch(() => {})
      schedulesApi.getClientRegistrations(profileId).then(setClassRegs).catch(() => {})
      membershipsApi.listForClient(profileId).then(setMemberships).catch(() => {})
      ratingsApi.myRatings(profileId).then(setRated).catch(() => {})
    }
  }

  useEffect(reload, [profileId])

  useEffect(() => {
    // Clients no longer self-complete a session — completion is coach-only
    // or automatic (30-min timeout), so this popup is coach-only too.
    if (role === 'COACH') {
      const done = getDone(doneKey)
      const needsPrompt = bookings.find(
        (b) => b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && !done.has(b.id)
      )
      setPromptBooking(needsPrompt ?? null)
    }

    /* "Don't remind me again" clears the whole rating queue and keeps it
       cleared. Nothing is lost by it: every completed session, class, package
       and membership carries its own stars on its card, so this silences the
       interruption rather than the ability to rate. The coach's completion
       prompt above is deliberately outside this — it drives an action the
       coach owes the client, not feedback they can decline to give. */
    if (muted) {
      setRatingBooking(null); setRatingClass(null)
      setRatingPackage(null); setRatingMembership(null)
      return
    }

    // US-13a — a client needs a rating chance for every completed session,
    // whether completed by the coach or auto-completed by the system —
    // neither touches this client's own rating step above.
    if (role === 'CLIENT') {
      /*
       * Rate it once it is over and paid for — both, not either.
       *
       * Card, credit, package and membership all settle when the booking is
       * made, so CONFIRMED is already true and only the clock is left to wait
       * on. Cash settles when the coach or gym says they were handed it, or an
       * hour after the session ends if nobody says otherwise — until then there
       * is nothing to rate, and the server refuses it anyway.
       *
       * The end time is checked separately from the status because a coach can
       * mark a session complete before it is due to finish, and asking a client
       * how it went while it is still running is asking too early.
       */
      const needsRating = bookings.find(
        (b) => b.status === 'COMPLETED'
          && isPast(b.scheduledEnd)
          && b.paymentConfirmationStatus === 'CONFIRMED'
          && !isRated(b.id)
          && rated.sessionStars[b.id] == null)
      setRatingBooking(needsRating ?? null)

      /*
       * One queue, one popup, in this order: session, class, package,
       * membership. Each only surfaces when nothing ahead of it is showing.
       *
       * The order runs from the most immediate thing the client did to the
       * least: they were in a session an hour ago, at a class today, and a
       * package or membership is a months-long thing whose end date is
       * incidental. Asking about the visit first is asking while it is fresh.
       *
       * The class step used to live on My Bookings instead of in this chain,
       * which meant it could open on top of a session rating and vanished the
       * moment the client navigated away. Both followed from it being outside
       * the queue, so it joined the queue.
       */
      const classDone = getDone(CLASS_DONE_KEY)
      /*
       * Same two conditions a session has to meet: over, and paid for.
       *
       * The end time is checked on both status branches — a gym can bulk-mark a
       * whole class attended before it has finished, and that shouldn't bring
       * the question forward. Card and membership places are CONFIRMED on
       * registration; a cash one waits for the gym to confirm it at the desk.
       */
      const needsClassRating = !needsRating
        ? classRegs.find(
            (r) => !isClassRated(r.id)
              && rated.classStars[r.id] == null
              && isPast(classEnd(r))
              && r.paymentConfirmationStatus === 'CONFIRMED'
              && (r.status === 'ATTENDED'
                  || (r.status === 'REGISTERED' && !classDone.has(r.id))))
        : undefined
      setRatingClass(needsClassRating ?? null)

      const needsPackageRating = !needsRating && !needsClassRating
        ? packages.find((p) => packageHasEnded(p, bookings) && !isPackageRated(p.id)
            && rated.packageStars[p.id] == null)
        : undefined
      setRatingPackage(needsPackageRating ?? null)

      // Last in line. Ended means the expiry date has passed; an unconfirmed
      // cash membership never counted as active, so there is nothing to review.
      const needsMembershipRating = !needsRating && !needsClassRating && !needsPackageRating
        ? memberships.find(
            (m) => isPast(m.expiresAt)
              && m.paymentConfirmationStatus === 'CONFIRMED'
              && !isMembershipRated(m.id)
              && rated.membershipStars[m.id] == null)
        : undefined
      setRatingMembership(needsMembershipRating ?? null)
    }
  }, [bookings, packages, classRegs, memberships, rated, muted, doneKey, role, settled])

  // Refreshed per class, since who can still be reviewed depends on which gym
  // and coach it belongs to.
  useEffect(() => {
    if (!ratingClass || !profileId) { setReviewEligibility(null); return }
    ratingsApi.reviewEligibility(profileId, {
      coachProfileId: ratingClass.coachProfileId ?? undefined,
      gymId: ratingClass.gymId ?? undefined,
    }).then(setReviewEligibility).catch(() => setReviewEligibility(null))
  }, [ratingClass, profileId])

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      // Only coaches manually complete now — clients just rate (see promptBooking
      // above), and the server enforces that rather than trusting this comment.
      await bookingsApi.complete(bookingId)
      markDone(doneKey, bookingId)
      setPromptBooking(null)
      showToast('Session completed')
      // US-13a — rating is a separate, independently-triggered step (see the
      // COMPLETED-but-unrated effect above), not chained directly onto
      // completion — reload() below is what lets that effect pick it up.
      reload()
    } catch (e: any) {
      showToast(e?.message || 'Could not mark as completed.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  async function submitRating(stars: number, reviewText: string) {
    if (!ratingBooking || !profileId) return
    setBusyId(`rate-${ratingBooking.id}`)
    try {
      await ratingsApi.submitCoachRating(ratingBooking.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markRated(ratingBooking.id)
      showToast('Rating submitted')
      setRatingBooking(null)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  /** A low rating (1-3 stars) can also flag the session for admin review —
   *  submits the rating first (so it's never lost), then opens the report form. */
  async function submitRatingAndReport(stars: number, reviewText: string) {
    if (!ratingBooking || !profileId) return
    const booking = ratingBooking
    setBusyId(`rate-${booking.id}`)
    try {
      await ratingsApi.submitCoachRating(booking.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markRated(booking.id)
      setRatingBooking(null)
      setDisputeBookingId(booking.id)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipRating() {
    if (ratingBooking) markRated(ratingBooking.id)
    setRatingBooking(null)
    advanceQueue()
  }

  async function submitPackageRating(stars: number, reviewText: string) {
    if (!ratingPackage || !profileId) return
    setBusyId(`rate-package-${ratingPackage.id}`)
    try {
      await ratingsApi.submitPackageRating(ratingPackage.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markPackageRated(ratingPackage.id)
      showToast('Rating submitted')
      setRatingPackage(null)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipPackageRating() {
    if (ratingPackage) markPackageRated(ratingPackage.id)
    setRatingPackage(null)
    advanceQueue()
  }

  /** The server only rates an ATTENDED class, so answering confirms attendance
   *  first — that is what the client is telling us by rating it. */
  async function confirmClassAttendance(reg: ClientClassRegistration) {
    if (reg.status === 'ATTENDED') return
    try {
      await ratingsApi.markClassAttended(reg.classScheduleId, profileId!)
    } catch { /* already attended, or the gym got there first — either is fine */ }
    markClassDone(reg.id)
  }

  async function submitClassRating(stars: number, reviewText: string) {
    if (!ratingClass || !profileId) return
    const reg = ratingClass
    setBusyId(`rate-class-${reg.id}`)
    try {
      await confirmClassAttendance(reg)
      await ratingsApi.submitGymRating(reg.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markClassRated(reg.id)
      showToast('Rating submitted')
      setRatingClass(null)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  /** Same low-rating escape hatch sessions get: rate first so it's never lost,
   *  then open the report form. */
  async function submitClassRatingAndReport(stars: number, reviewText: string) {
    if (!ratingClass || !profileId) return
    const reg = ratingClass
    setBusyId(`rate-class-${reg.id}`)
    try {
      await confirmClassAttendance(reg)
      await ratingsApi.submitGymRating(reg.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markClassRated(reg.id)
      setRatingClass(null)
      setDisputeClassReg(reg)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipClassRating() {
    // Skipping is an answer — asking again next visit is what made this nag.
    if (ratingClass) { markClassRated(ratingClass.id); markClassDone(ratingClass.id) }
    setRatingClass(null)
    advanceQueue()
  }

  async function submitMembershipRating(stars: number, reviewText: string) {
    if (!ratingMembership || !profileId) return
    const m = ratingMembership
    setBusyId(`rate-membership-${m.id}`)
    try {
      await ratingsApi.submitMembershipRating(m.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      markMembershipRated(m.id)
      showToast('Rating submitted')
      setRatingMembership(null)
      advanceQueue()
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipMembershipRating() {
    if (ratingMembership) markMembershipRated(ratingMembership.id)
    setRatingMembership(null)
    advanceQueue()
  }

  /** "Don't remind me again" — every rating popup, for good, not just this one.
   *  The thing on screen is left unrated rather than marked skipped: the client
   *  said they don't want to be asked, not that they have nothing to say, and
   *  its card keeps the stars ready for whenever they do. */
  function dontRemindAgain() {
    muteRatingPrompts()
    setMuted(true)
    showToast('You won’t be asked again — you can still rate from your bookings')
  }

  async function handleRaiseClassDispute(reason: string) {
    if (!user || !disputeClassReg) return
    const reg = disputeClassReg
    setDisputeClassReg(null)
    markClassDone(reg.id)
    markClassRated(reg.id)
    try {
      await disputesApi.raise({ classRegistrationId: reg.id, raisedByUserId: user.id, reason })
      showToast('Issue reported')
      reload()
    } catch {
      showToast('Could not submit issue.', 'error')
    }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    markDone(doneKey, id)
    if (promptBooking?.id === id) setPromptBooking(null)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported')
      reload()
    } catch {
      showToast('Could not submit issue.', 'error')
    }
  }

  return {
    promptBooking, setPromptBooking,
    disputeBookingId, setDisputeBookingId,
    ratingBooking, setRatingBooking,
    ratingPackage, setRatingPackage,
    ratingClass, setRatingClass,
    ratingMembership, setRatingMembership,
    disputeClassReg, setDisputeClassReg,
    reviewEligibility,
    busyId, role,
    handleComplete, handleRaiseDispute, submitRating, submitRatingAndReport, skipRating,
    submitPackageRating, skipPackageRating,
    submitClassRating, submitClassRatingAndReport, skipClassRating, handleRaiseClassDispute,
    submitMembershipRating, skipMembershipRating,
    dontRemindAgain,
  }
}
