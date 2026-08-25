/**
 * Where a purchased package or membership sits in its own life: still usable,
 * finished, or close enough to finished that the coach or gym should be
 * thinking about the renewal conversation.
 *
 * Packages come in two shapes and memberships in one, but all three answer the
 * same two questions — how much of the allowance is gone, and how much of the
 * window is gone. Whichever question applies to a given holding is the one that
 * decides; a session bundle has no end date and a time-based package has no
 * session tally, so each simply skips the ratio it can't answer.
 */

/** At or past this much of the allowance or the window, a holding is close
 *  enough to done to warrant flagging. */
export const EXPIRING_SOON_RATIO = 0.75

export interface Holding {
  /** Sessions the holding started with. Null for a time-based one. */
  sessionsTotal?: number | null
  sessionsRemaining?: number | null
  /** When the window opened — a membership's start, a package's purchase. */
  startsAt?: string | null
  /** When it closes. Null for a session bundle, which lasts until it's used up. */
  expiresAt?: string | null
}

/** How much of the session allowance has been consumed, 0–1. Null when the
 *  holding isn't measured in sessions. */
export function sessionsUsedRatio(h: Holding): number | null {
  const total = h.sessionsTotal
  const remaining = h.sessionsRemaining
  if (total == null || remaining == null || total <= 0) return null
  return Math.min(1, Math.max(0, (total - remaining) / total))
}

/** How much of the access window has elapsed, 0–1. Null when the holding has
 *  no window, or has one too malformed to measure against. */
export function timeElapsedRatio(h: Holding, now = Date.now()): number | null {
  if (!h.expiresAt || !h.startsAt) return null
  const start = new Date(h.startsAt).getTime()
  const end = new Date(h.expiresAt).getTime()
  if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) return null
  return Math.min(1, Math.max(0, (now - start) / (end - start)))
}

/** Nothing left to use: the sessions are gone or the window has closed. */
export function isHoldingCompleted(h: Holding, now = Date.now()): boolean {
  if (h.sessionsRemaining != null && h.sessionsRemaining <= 0) return true
  if (h.expiresAt) {
    const end = new Date(h.expiresAt).getTime()
    if (Number.isFinite(end) && end <= now) return true
  }
  return false
}

/**
 * Still usable, but 75% or more of it is spent — by sessions, by time, or by
 * whichever of the two the holding actually has. A finished holding is not
 * "expiring soon"; it has already expired, and lives under Completed instead.
 */
export function isExpiringSoon(h: Holding, now = Date.now()): boolean {
  if (isHoldingCompleted(h, now)) return false
  const bySessions = sessionsUsedRatio(h)
  const byTime = timeElapsedRatio(h, now)
  return (bySessions != null && bySessions >= EXPIRING_SOON_RATIO)
      || (byTime != null && byTime >= EXPIRING_SOON_RATIO)
}

/** A purchased package read as a holding: a session bundle runs on its session
 *  tally, a time-based one on the window from purchase to expiry. Shared so the
 *  coach's Clients page, the coach's Packages page and the gym's per-coach
 *  panel can't drift on what "active" means. */
export function packageHolding(p: {
  sessionCount: number | null
  sessionsRemaining: number | null
  purchasedAt: string
  expiresAt: string | null
}): Holding {
  return {
    sessionsTotal: p.sessionCount,
    sessionsRemaining: p.sessionsRemaining,
    startsAt: p.purchasedAt,
    expiresAt: p.expiresAt,
  }
}

/** Case- and whitespace-insensitive "does this name contain what was typed".
 *  A blank query matches everything, so an untouched search box filters out
 *  nothing. */
export function matchesName(name: string | null | undefined, query: string): boolean {
  const q = query.trim().toLowerCase()
  if (!q) return true
  return (name ?? '').toLowerCase().includes(q)
}

/** The local calendar day of an ISO timestamp, as `yyyy-mm-dd`.
 *
 * Built from the local getters rather than `toISOString().slice(0, 10)`, which
 * converts to UTC first and so files an evening session in Alexandria under the
 * next day. */
export function dayKey(iso: string): string {
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${month}-${day}`
}
