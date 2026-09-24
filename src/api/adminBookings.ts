import { api } from './client'
import type { BookingLifecycleStatus } from '../types'

/** One booking on Admin → Bookings — every status, the admin's whole view. */
export interface AdminBookingRow {
  id: number
  /** Null for an EXTERNAL booking — no FitLink client behind it. */
  clientProfileId: number | null
  clientName: string
  /** Null for a class with no coach. */
  coachProfileId: number | null
  coachName: string | null
  gymId: number | null
  gymName: string | null
  /** How the session was funded, or CLASS for a class place. EXTERNAL: a
   *  session the coach booked outside FitLink, never paid through it. */
  kind: 'SESSION' | 'PACKAGE' | 'MEMBERSHIP' | 'CLASS' | 'EXTERNAL'
  /** The session type — or, for a class place, the class's name. */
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
  /** FITLINK, or EXTERNAL: booked by the coach or gym outside FitLink (phase_bq). */
  bookingSource?: 'FITLINK' | 'EXTERNAL'
  clientType?: 'FITLINK' | 'EXTERNAL'
  /** The phone the coach or gym typed, for an EXTERNAL booking only. */
  externalClientPhone?: string | null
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

/** Sessions and class places share every shape and rule; only the path
 *  differs. One function per path, so every URL is a literal the call-surface
 *  check (FrontendCallSurfaceTest) can read. */
export type AdminBookingType = 'sessions' | 'classes'

function query(f: AdminBookingFilters) {
  const params = new URLSearchParams()
  if (f.status) params.set('status', f.status)
  if (f.from) params.set('from', f.from)
  if (f.to) params.set('to', f.to)
  if (f.q) params.set('q', f.q)
  params.set('page', String(f.page ?? 0))
  params.set('size', String(f.size ?? 25))
  return params.toString()
}

export const adminBookingsApi = {
  listSessions: (f: AdminBookingFilters) =>
    api.get<AdminBookingPage>(`/api/admin/bookings?${query(f)}`),
  listClasses: (f: AdminBookingFilters) =>
    api.get<AdminBookingPage>(`/api/admin/class-registrations?${query(f)}`),

  sessionDetail: (id: number) =>
    api.get<AdminBookingDetail>(`/api/admin/bookings/${id}`),
  classDetail: (id: number) =>
    api.get<AdminBookingDetail>(`/api/admin/class-registrations/${id}`),

  /** Cancel, no-show, or a correction. The server re-checks the transition. */
  setSessionStatus: (id: number, status: BookingLifecycleStatus, reason?: string) =>
    api.patch<AdminBookingDetail>(`/api/admin/bookings/${id}/status`, { status, reason }),
  setClassStatus: (id: number, status: BookingLifecycleStatus, reason?: string) =>
    api.patch<AdminBookingDetail>(`/api/admin/class-registrations/${id}/status`, { status, reason }),

  /** The manual refund of a booking or class place an admin cancelled or no-showed. Once. */
  refundSession: (id: number, reason?: string) =>
    api.post<AdminBookingDetail>(`/api/admin/bookings/${id}/refund`, { reason }),
  refundClass: (id: number, reason?: string) =>
    api.post<AdminBookingDetail>(`/api/admin/class-registrations/${id}/refund`, { reason }),
}
