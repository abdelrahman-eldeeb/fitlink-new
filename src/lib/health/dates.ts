import type { LocalDateKey } from './types.ts'

/**
 * Calendar days for step counts.
 *
 * "Today's steps" means the day on the user's own wall clock, so everything
 * here works in local calendar days, never in UTC and never in 24-hour spans:
 *
 * - A day key is read off a `Date` with the local getters. `toISOString()` would
 *   give Cairo's 00:30 as the previous UTC day.
 * - Adding days is done on the key itself, as pure calendar arithmetic, so a
 *   23- or 25-hour DST day cannot skip or repeat a date. (Egypt moves 00:00 to
 *   01:00 on its spring change — a "midnight + 24h" loop would drift.)
 * - The native side is handed keys plus the IANA zone and cuts the day
 *   boundaries itself with a calendar, not with offsets computed here.
 *
 * Travel needs nothing special: the key is re-derived from the clock on every
 * read, so crossing a zone moves "today" with the phone.
 */

const KEY = /^(\d{4})-(\d{2})-(\d{2})$/

/** The longest range one read may ask for. A guard, not a product limit. */
export const MAX_RANGE_DAYS = 366

export function localDateKey(at: Date = new Date()): LocalDateKey {
  return `${at.getFullYear()}-${pad(at.getMonth() + 1)}-${pad(at.getDate())}`
}

export function isLocalDateKey(value: unknown): value is LocalDateKey {
  if (typeof value !== 'string') return false
  const m = KEY.exec(value)
  if (!m) return false
  const d = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3])))
  // Rejects 2026-02-30, which Date would quietly roll into March.
  return d.getUTCFullYear() === Number(m[1]) && d.getUTCMonth() === Number(m[2]) - 1
    && d.getUTCDate() === Number(m[3])
}

/** Calendar arithmetic on a key — immune to DST because no clock is involved. */
export function addDays(key: LocalDateKey, days: number): LocalDateKey {
  const [y, m, d] = parts(key)
  const next = new Date(Date.UTC(y, m - 1, d + days))
  return `${next.getUTCFullYear()}-${pad(next.getUTCMonth() + 1)}-${pad(next.getUTCDate())}`
}

/** Whole calendar days from `a` to `b` (negative when b is earlier). */
export function daysBetween(a: LocalDateKey, b: LocalDateKey): number {
  const [ay, am, ad] = parts(a)
  const [by, bm, bd] = parts(b)
  return Math.round((Date.UTC(by, bm - 1, bd) - Date.UTC(ay, am - 1, ad)) / 86_400_000)
}

/** Every key from start to end inclusive. Throws on a reversed or oversized range. */
export function enumerateDays(start: LocalDateKey, end: LocalDateKey): LocalDateKey[] {
  const span = daysBetween(start, end)
  if (span < 0) throw new RangeError(`range ends before it starts: ${start}..${end}`)
  if (span + 1 > MAX_RANGE_DAYS) throw new RangeError(`range longer than ${MAX_RANGE_DAYS} days`)
  return Array.from({ length: span + 1 }, (_, i) => addDays(start, i))
}

/** The device's IANA zone, e.g. "Africa/Cairo". Sent to native so both sides
 *  agree on where a day starts. */
export function deviceTimeZone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

/** Milliseconds until the next local midnight — for re-reading when the day
 *  rolls over while the screen is open. Built with the local constructor, so a
 *  midnight that DST skips resolves to the first instant that exists. */
export function msUntilNextLocalDay(now: Date = new Date()): number {
  const next = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)
  return Math.max(1_000, next.getTime() - now.getTime())
}

function parts(key: LocalDateKey): [number, number, number] {
  if (!isLocalDateKey(key)) throw new RangeError(`not a YYYY-MM-DD date: ${String(key)}`)
  const m = KEY.exec(key)!
  return [Number(m[1]), Number(m[2]), Number(m[3])]
}

function pad(n: number): string {
  return String(n).padStart(2, '0')
}
