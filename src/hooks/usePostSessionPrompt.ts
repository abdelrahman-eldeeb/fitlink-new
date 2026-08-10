import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../components/Toast'
import { bookingsApi } from '../api/bookings'
import { disputesApi } from '../api/admin'
import { ratingsApi } from '../api/ratings'
import { packagesApi } from '../api/packages'
import type { BookingResponse, ClientPackageResponse } from '../types'

function isPast(str: string) { return new Date(str) < new Date() }

function getDone(key: string): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(key) ?? '[]')) }
  catch { return new Set() }
}
function markDone(key: string, id: number) {
  const s = getDone(key); s.add(id)
  localStorage.setItem(key, JSON.stringify([...s]))
}

// US-13a — separate from doneKey: a client's booking counts as "done" the
// moment they acknowledge the popup (mark complete / report an issue /
// even an in-person session they can't act on yet), but it isn't
// "rated" until they actually submit or skip a rating. An in-person
// session completed by the COACH never runs through this client's
// handleComplete at all, so rating eligibility has to be tracked and
// checked independently of the completion popup.
const RATED_KEY = 'fitlink_client_rated_sessions'
function isRated(id: number) { return getDone(RATED_KEY).has(id) }
function markRated(id: number) { markDone(RATED_KEY, id) }

// Same pattern, for a package that's ended (sessions exhausted or expired).
const PACKAGE_RATED_KEY = 'fitlink_client_rated_packages'
function isPackageRated(id: number) { return getDone(PACKAGE_RATED_KEY).has(id) }
function markPackageRated(id: number) { markDone(PACKAGE_RATED_KEY, id) }
/**
 * Mirrors PackageRatingServiceImpl.hasEnded.
 *
 * sessionsRemaining hits zero when the last session is *booked*, which can be
 * well before it happens — so a package is only finished once nothing bought
 * with it is still upcoming.
 */
function packageHasEnded(p: ClientPackageResponse, bookings: BookingResponse[]) {
  const now = new Date()
  const expired = p.expiresAt != null && new Date(p.expiresAt) < now
  const stillToCome = bookings.some(
    b => b.clientPackageId === p.id
      && b.status === 'CONFIRMED'
      && new Date(b.scheduledEnd) > now)
  const exhausted = p.sessionsRemaining != null && p.sessionsRemaining <= 0 && !stillToCome
  return expired || exhausted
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
  const [busyId, setBusyId] = useState<string | null>(null)
  const { showToast } = useToast()

  function reload() {
    if (!profileId) return
    listBookings(profileId).then(setBookings).catch(() => {})
    if (role === 'CLIENT') {
      packagesApi.listForClient(profileId).then(setPackages).catch(() => {})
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

    // US-13a — a client needs a rating chance for every completed session,
    // whether completed by the coach or auto-completed by the system —
    // neither touches this client's own rating step above.
    if (role === 'CLIENT') {
      // Only a session whose payment actually settled can be rated — the server
      // rejects the rest, so prompting for them would be a dead end. A cash
      // session stays PENDING until confirmed (or auto-confirmed an hour after
      // it ends), and one marked unpaid is REJECTED and cancelled.
      const needsRating = bookings.find(
        (b) => b.status === 'COMPLETED'
          && b.paymentConfirmationStatus === 'CONFIRMED'
          && !isRated(b.id))
      setRatingBooking(needsRating ?? null)

      // Package rating is its own independent step too — only surfaced once
      // there's no session rating already showing, so they never stack.
      if (!needsRating) {
        const needsPackageRating = packages.find(
          (p) => packageHasEnded(p, bookings) && !isPackageRated(p.id))
        setRatingPackage(needsPackageRating ?? null)
      }
    }
  }, [bookings, packages, doneKey, role])

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      // Only coaches manually complete now — clients just rate (see promptBooking above).
      await bookingsApi.complete(bookingId, 'COACH')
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
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipRating() {
    if (ratingBooking) markRated(ratingBooking.id)
    setRatingBooking(null)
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
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
    } finally {
      setBusyId(null)
    }
  }

  function skipPackageRating() {
    if (ratingPackage) markPackageRated(ratingPackage.id)
    setRatingPackage(null)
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
    busyId, role,
    handleComplete, handleRaiseDispute, submitRating, submitRatingAndReport, skipRating,
    submitPackageRating, skipPackageRating,
  }
}
