import { ApiError } from '../api/client'

/**
 * The backend refuses new bookings and class registrations while a late-
 * cancellation fee is outstanding (US-22b, enforced in BookingServiceImpl and
 * ClassRegistrationServiceImpl). That fee is paid on My Credit, which makes it
 * the one booking error the user cannot resolve on the page they are standing
 * on — so it earns a modal with a route out, rather than a red line under a
 * button that will never work.
 *
 * Matched on the message text because the API returns no error codes; both
 * guards share this exact opening sentence.
 */
const UNPAID_FEE_PREFIX = 'You have an unpaid late-cancellation fee'

export function isUnpaidFeeError(err: unknown): boolean {
  return err instanceof ApiError
    && err.status === 409
    && err.message.startsWith(UNPAID_FEE_PREFIX)
}

export const UNPAID_FEE_MODAL = {
  title: 'Unpaid cancellation fee',
  message:
    'You have an unpaid late-cancellation fee. Settle it on My Credit and you can book again straight away.',
  fix: { label: 'Pay the fee', to: '/client/credit' },
} as const
