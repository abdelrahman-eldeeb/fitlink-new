/**
 * What an affiliated coach actually keeps out of a headline price.
 *
 * `gymRevenueSharePercentage` on the coach profile is the **gym's** cut, not
 * the coach's — the gym sets it as "the coach keeps 60%" and the backend
 * stores 40. So the coach's share is the complement, and an independent coach
 * (null percentage) keeps the lot.
 *
 * This is a display conversion only. The authoritative split is
 * `Payment.coachPayoutAmount`, written when the money actually lands; this is
 * for screens that show a price before any payment row exists — an upcoming
 * session, a class on the schedule.
 */

/** The coach's percentage, 0–100. 100 when they're independent. */
export function coachSharePercentage(gymRevenueSharePercentage: number | null | undefined): number {
  if (gymRevenueSharePercentage == null) return 100
  // Clamped because a malformed percentage should quietly degrade to a
  // sensible figure rather than render a negative price.
  return Math.min(100, Math.max(0, 100 - gymRevenueSharePercentage))
}

/** A price reduced to the coach's cut, rounded to the piastre. */
export function coachShareOf(
  price: number | string | null | undefined,
  gymRevenueSharePercentage: number | null | undefined,
): number {
  const gross = typeof price === 'string' ? parseFloat(price) : price
  if (gross == null || !Number.isFinite(gross)) return 0
  const pct = coachSharePercentage(gymRevenueSharePercentage)
  return Math.round(gross * pct) / 100
}

/** Whether the figure shown is actually a share of something bigger — i.e.
 *  worth labelling. An independent coach keeps 100%, so their price is just
 *  the price and needs no explanation. */
export function isSharedRevenue(gymRevenueSharePercentage: number | null | undefined): boolean {
  return gymRevenueSharePercentage != null && gymRevenueSharePercentage > 0
}
