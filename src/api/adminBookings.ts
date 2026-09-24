import { api } from './client'
import type { BookingLifecycleStatus } from '../types'

/** One booking on Admin → Bookings — every status, the admin's whole view. */
export interface AdminBookingRow {
  id: number
  clientProfileId: number
  clientName: string
  coachProfileId: number
  coachName: string
  gymId: number | null
  gymName: string | null
  /** How the session was funded. */
  kind: 'SESSION' | 'PACKAGE' | 'MEMBERSHIP'
  sessionType: string
  deliveryMode: 'IN_PERSON' | 'ONLINE' | null
  scheduledStart: string
  scheduledEnd: string
  lifecycleStatus: BookingLifecycleStatus
  price: number
  paymentMethod: string | null
  paymentConfirmationStatus: string | null
  attendedAt: string | null
  completedAt: string | null
  completedBy: string | null
  cancelledAt: string | null
  cancelledBy: 'CLIENT' | 'COACH' | 'ADMIN' | 'SYSTEM' | null
  noShowAt: string | null
  adminRefundedAt: string | null
  adminRefundAmount: number | null
  /** What the server will accept as the next status, right now. */
  allowedTransitions: BookingLifecycleStatus[]
  refundable: boolean
}

export interface AdminBookingPage {
  items: AdminBookingRow[]
  page: number
  size: number
  hasMore: boolean
  total: number
  /** How many bookings of each status the date and search filters match. */
  counts: Partial<Record<BookingLifecycleStatus, number>>
}

export interface AdminBookingDetail {
  booking: AdminBookingRow
  clientPackageId: number | null
  clientMembershipId: number | null
  paymentId: number | null
  paymentAmount: number | null
  paymentStatus: string | null
  settlementStatus: string | null
  refundableAmount: number
  scannedAt: string | null
  scannedByName: string | null
  clientNoShowStrikes: number
  coachCancellationStrikes: number
  history: { fromStatus: string; toStatus: string; actorName: string | null; reason: string | null; changedAt: string }[]
}

export interface AdminBookingFilters {
  status?: BookingLifecycleStatus
  from?: string
  to?: string
  q?: string
  page?: number
  size?: number
}

export const adminBookingsApi = {
  list: (f: AdminBookingFilters) => {
    const params = new URLSearchParams()
    if (f.status) params.set('status', f.status)
    if (f.from) params.set('from', f.from)
    if (f.to) params.set('to', f.to)
    if (f.q) params.set('q', f.q)
    params.set('page', String(f.page ?? 0))
    params.set('size', String(f.size ?? 25))
    return api.get<AdminBookingPage>(`/api/admin/bookings?${params.toString()}`)
  },

  detail: (bookingId: number) =>
    api.get<AdminBookingDetail>(`/api/admin/bookings/${bookingId}`),

  /** Cancel, no-show, or a correction. The server re-checks the transition. */
  setStatus: (bookingId: number, status: BookingLifecycleStatus, reason?: string) =>
    api.patch<AdminBookingDetail>(`/api/admin/bookings/${bookingId}/status`, { status, reason }),

  /** The manual refund of a booking an admin cancelled or no-showed. Once. */
  refund: (bookingId: number, reason?: string) =>
    api.post<AdminBookingDetail>(`/api/admin/bookings/${bookingId}/refund`, { reason }),
}
