/**
 * Shared rating bookkeeping.
 *
 * Two places ask the client to rate the same things — the layout-level popup
 * queue (usePostSessionPrompt) and the stars on each completed card — so the
 * threshold for offering a problem report, and the localStorage sets that
 * record "this one has been answered", have to be one definition rather than
 * a copy in each. They were previously duplicated across usePostSessionPrompt
 * and My Bookings, which is why rating in one place could leave the other
 * still asking.
 */

import type { TFunction } from 'i18next'
import type { BookingResponse, ClientPackageResponse } from '../types'

/**
 * "Your review will be posted for …", as one whole translated sentence.
 *
 * Both class-rating surfaces used to splice an English fragment ("the gym and
 * Ahmed") into a translated frame, so Arabic read half in English — and the
 * popup did not translate the frame either (English-copy finding, HANDOFF §0.0).
 * Null when the review is spent on both sides.
 */
export function reviewTargetNote(t: TFunction, gym: boolean, coachName: string | null): string | null {
  if (gym && coachName) return t('rating.reviewForGymAndCoach', { name: coachName })
  if (gym) return t('rating.reviewForGym')
  if (coachName) return t('rating.reviewForCoach', { name: coachName })
  return null
}

/** A rating of 3 stars or below is also offered a chance to report a problem. */
export const LOW_RATING_THRESHOLD = 3

export function isLowRating(stars: number) {
  return stars > 0 && stars <= LOW_RATING_THRESHOLD
}

/**
 * Mirrors PackageRatingServiceImpl.hasEnded — the server refuses to rate a
 * package that hasn't, so the popup and the My Packages card have to agree
 * with it and with each other.
 *
 * sessionsRemaining hits zero when the last session is *booked*, which can be
 * well before it happens — so a package is only finished once nothing bought
 * with it is still upcoming.
 */
export function packageHasEnded(p: ClientPackageResponse, bookings: BookingResponse[]) {
  const now = new Date()
  const expired = p.expiresAt != null && new Date(p.expiresAt) < now
  const stillToCome = bookings.some(
    b => b.clientPackageId === p.id
      && b.status === 'CONFIRMED'
      && new Date(b.scheduledEnd) > now)
  const exhausted = p.sessionsRemaining != null && p.sessionsRemaining <= 0 && !stillToCome
  return expired || exhausted
}

// ── localStorage sets ────────────────────────────────────────────────────────

export const SESSION_DONE_KEY = 'fitlink_session_done'
export const CLASS_DONE_KEY   = 'fitlink_class_done'

/** "Rated" here means answered, not necessarily rated: skipping is an answer,
 *  and asking again next visit is what made this a nag. The server's my-ratings
 *  map is what actually knows the star value — see MyRatingsResponse. */
export const SESSION_RATED_KEY    = 'fitlink_client_rated_sessions'
export const CLASS_RATED_KEY      = 'fitlink_client_rated_classes'
export const PACKAGE_RATED_KEY    = 'fitlink_client_rated_packages'
export const MEMBERSHIP_RATED_KEY = 'fitlink_client_rated_memberships'

export function getDone(key: string): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(key) ?? '[]')) }
  catch { return new Set() }
}

export function markDone(key: string, id: number) {
  const s = getDone(key); s.add(id)
  localStorage.setItem(key, JSON.stringify([...s]))
}

// ── "Don't remind me again" ──────────────────────────────────────────────────

const MUTED_KEY = 'fitlink_rating_prompts_muted'

/** Silences the rating popups for good — every kind, not just the one on
 *  screen when it was pressed. It does not withdraw the ability to rate: the
 *  stars stay on every completed card, which is the whole reason muting the
 *  interruption is safe to offer. */
export function ratingPromptsMuted() {
  return localStorage.getItem(MUTED_KEY) === '1'
}

export function muteRatingPrompts() {
  localStorage.setItem(MUTED_KEY, '1')
}
