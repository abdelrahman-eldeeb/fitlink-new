import type { BookingResponse } from '../types'

/**
 * The booking lifecycle as every role but admin sees it (owner decision
 * 2026-09-23): UPCOMING, ACTIVE and ATTENDED sit under Upcoming, COMPLETED
 * under Completed. The server decides which a booking is (`lifecycleStatus`);
 * nothing here reads the clock. CANCELLED and NO_SHOW never reach these lists —
 * the server leaves them out — and would fall in neither tab if they did.
 */
export function isUpcomingBooking(b: BookingResponse): boolean {
  return b.lifecycleStatus === 'UPCOMING' || b.lifecycleStatus === 'ACTIVE'
    || b.lifecycleStatus === 'ATTENDED'
}

export function isCompletedBooking(b: BookingResponse): boolean {
  return b.lifecycleStatus === 'COMPLETED'
}
