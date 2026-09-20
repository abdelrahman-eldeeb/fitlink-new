import { ApiError } from '../api/client'

/**
 * The backend refuses everything that books or buys while the client owes
 * money — an unpaid cash payment or a late-cancellation fee (ClientDebtGuard:
 * bookings, class places, packages, memberships, waitlists, a client-proposed
 * reschedule, perks) — and everything that uses what they already hold:
 * drawing a pass, showing a code, accepting a coach's new time. That is paid
 * on My Credit, which makes it the one
 * refusal the user cannot resolve on the page they are standing on — so it
 * earns a modal with a route out (OutstandingDebtModal), rather than a red
 * line under a button that will never work.
 *
 * Matched on the error code the server sends for exactly this refusal. The
 * old message prefix is still accepted so an older backend keeps working.
 */
const DEBT_CODE = 'OUTSTANDING_DEBT'
const UNPAID_FEE_PREFIX = 'You have an unpaid late-cancellation fee'

export function isUnpaidFeeError(err: unknown): boolean {
  if (!(err instanceof ApiError) || err.status !== 409) return false
  const body = err.body as { error?: unknown } | null
  return (body && typeof body === 'object' && body.error === DEBT_CODE)
    || err.message.startsWith(UNPAID_FEE_PREFIX)
}
