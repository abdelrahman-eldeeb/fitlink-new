import { useCallback, useEffect, useState } from 'react'
import { useToast } from '../components/Toast'
import { ratingsApi } from '../api/ratings'
import type { ClientClassRegistration } from '../api/schedules'
import type { MyRatingsResponse } from '../types'
import {
  CLASS_DONE_KEY, CLASS_RATED_KEY, MEMBERSHIP_RATED_KEY, PACKAGE_RATED_KEY,
  SESSION_RATED_KEY, markDone,
} from '../lib/rating'

const EMPTY: MyRatingsResponse = {
  sessionStars: {}, classStars: {}, packageStars: {}, membershipStars: {},
  reviewedCoachIds: [], reviewedGymIds: [],
}

/**
 * The client's own ratings, plus the four ways to add one from a card.
 *
 * Rating from a card and rating from the popup are the same act, so this also
 * writes the popup's localStorage "answered" markers: without that, rating a
 * session on My Bookings would still leave the layout popup asking about it
 * until the next page load refetched this map.
 *
 * Submission is optimistic in one direction only — the stars go into local
 * state on success, never before — because the server has the final say on
 * whether a thing was rateable at all (it refuses an unpaid session, an
 * unfinished package, a second rating), and a star that appeared and then
 * vanished would read as data loss.
 */
export function useMyRatings(profileId: number | null) {
  const [myRatings, setMyRatings] = useState<MyRatingsResponse>(EMPTY)
  const [busyKey, setBusyKey] = useState<string | null>(null)
  /**
   * Whether the ratings map failed to load, as opposed to being genuinely empty.
   *
   * This used to be swallowed. The two states look identical in the data — an
   * empty map either way — but mean opposite things to a card: "you haven't
   * rated this" versus "we don't know". Swallowing it drew live stars over
   * ratings that already existed, and submitting then argued back with "you
   * already rated this". A card that doesn't know says so instead.
   */
  const [loadError, setLoadError] = useState<string | null>(null)
  const { showToast } = useToast()

  const reload = useCallback(() => {
    if (!profileId) return
    setLoadError(null)
    ratingsApi.myRatings(profileId)
      .then(r => { setMyRatings(r); setLoadError(null) })
      .catch(e => setLoadError(e?.message || 'Could not load your ratings.'))
  }, [profileId])

  useEffect(reload, [reload])

  /**
   * Shared tail of all four: run the call, record the stars, settle the popup.
   *
   * Returns whether it landed, so a "submit and report" caller only opens the
   * report form once the rating is safely in — the popup's rule, kept here:
   * rate first so the stars are never lost to a failed report.
   */
  async function submit(
    key: string,
    field: keyof MyRatingsResponse,
    id: number,
    stars: number,
    call: () => Promise<unknown>,
    ratedKey: string,
  ): Promise<boolean> {
    if (!profileId) return false
    setBusyKey(key)
    try {
      await call()
      setMyRatings(prev => ({ ...prev, [field]: { ...prev[field], [id]: stars } }))
      markDone(ratedKey, id)
      showToast('Rating submitted')
      return true
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.', 'error')
      return false
    } finally {
      setBusyKey(null)
    }
  }

  /* reviewText is passed straight through, blank normalised to null. Whether
     the prose is actually kept is the server's call: it caps written reviews at
     one per coach and one per gym and silently drops the extra, which is the
     same backstop the popup relies on. Stars are never capped. */
  const prose = (t: string) => (t.trim() ? t : null)

  function rateSession(bookingId: number, stars: number, reviewText = '') {
    return submit(
      `rate-${bookingId}`, 'sessionStars', bookingId, stars,
      () => ratingsApi.submitCoachRating(bookingId, {
        clientProfileId: profileId!, stars, reviewText: prose(reviewText),
      }),
      SESSION_RATED_KEY)
  }

  /** The server only rates an ATTENDED class, so answering confirms attendance
   *  first — that is what the client is telling us by rating it. Mirrors
   *  usePostSessionPrompt's confirmClassAttendance. */
  function rateClass(reg: ClientClassRegistration, stars: number, reviewText = '') {
    return submit(
      `rate-class-${reg.id}`, 'classStars', reg.id, stars,
      async () => {
        if (reg.status !== 'ATTENDED') {
          await ratingsApi.markClassAttended(reg.classScheduleId, profileId!)
            .catch(() => { /* already attended, or the gym got there first */ })
          markDone(CLASS_DONE_KEY, reg.id)
        }
        await ratingsApi.submitGymRating(reg.id, {
          clientProfileId: profileId!, stars, reviewText: prose(reviewText),
        })
      },
      CLASS_RATED_KEY)
  }

  function ratePackage(clientPackageId: number, stars: number, reviewText = '') {
    return submit(
      `rate-package-${clientPackageId}`, 'packageStars', clientPackageId, stars,
      () => ratingsApi.submitPackageRating(clientPackageId, {
        clientProfileId: profileId!, stars, reviewText: prose(reviewText),
      }),
      PACKAGE_RATED_KEY)
  }

  function rateMembership(clientMembershipId: number, stars: number, reviewText = '') {
    return submit(
      `rate-membership-${clientMembershipId}`, 'membershipStars', clientMembershipId, stars,
      () => ratingsApi.submitMembershipRating(clientMembershipId, {
        clientProfileId: profileId!, stars, reviewText: prose(reviewText),
      }),
      MEMBERSHIP_RATED_KEY)
  }

  return {
    myRatings, busyKey, loadError, reload,
    rateSession, rateClass, ratePackage, rateMembership,
  }
}
