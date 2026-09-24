import { api } from './client'
import type {
  AttachCalendarEventRequest,
  AvailabilitySlotResponse,
  BookingResponse,
  CreateAvailabilitySlotRequest,
  CreateBookingRequest,
  ExternalClientRequest,
  SessionNoteResponse,
  UpdateAvailabilitySlotRequest,
} from '../types'

export const bookingsApi = {
  createSlot: (coachProfileId: number, req: CreateAvailabilitySlotRequest) =>
    api.post<AvailabilitySlotResponse>(`/api/coaches/${coachProfileId}/availability`, req),

  listOpenSlots: (coachProfileId: number, fromDate?: string) =>
    api.get<AvailabilitySlotResponse[]>(
      `/api/coaches/${coachProfileId}/availability${fromDate ? `?fromDate=${fromDate}` : ''}`
    ),

  // US-43a — same window, but includes booked slots too (for waitlisting).
  /** Coach withdraws an unbooked slot, allowed until 6h before it starts. */
  cancelSlot: (coachProfileId: number, slotId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/availability/${slotId}`),

  /** Retime a slot or change how many clients it seats. Same 6h notice rule
   *  as cancelling, except that raising capacity is allowed at any time. */
  updateSlot: (coachProfileId: number, slotId: number, req: UpdateAvailabilitySlotRequest) =>
    api.patch<AvailabilitySlotResponse>(
      `/api/coaches/${coachProfileId}/availability/${slotId}`, req),

  listUpcomingSlots: (coachProfileId: number, fromDate?: string) =>
    api.get<AvailabilitySlotResponse[]>(
      `/api/coaches/${coachProfileId}/availability/all${fromDate ? `?fromDate=${fromDate}` : ''}`
    ),

  /** phase_bq — the coach books someone who booked with them directly into
   *  one of their own slots. One seat; no payment, account or QR code. */
  createExternal: (coachProfileId: number, availabilitySlotId: number, req: ExternalClientRequest) =>
    api.post<BookingResponse>(`/api/coaches/${coachProfileId}/external-bookings`,
      { availabilitySlotId, ...req }),

  /** Name and phone only. Cancelling goes through coachCancel, which for an
   *  external booking has no window, fee or refund. */
  updateExternal: (coachProfileId: number, bookingId: number, req: ExternalClientRequest) =>
    api.patch<BookingResponse>(`/api/coaches/${coachProfileId}/external-bookings/${bookingId}`, req),

  createBooking: (req: CreateBookingRequest, idempotencyKey: string) =>
    api.postIdempotent<BookingResponse>('/api/bookings', idempotencyKey, req),

  attachCalendarEvent: (bookingId: number, req: AttachCalendarEventRequest) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/calendar-event`, req),

  getById: (bookingId: number) => api.get<BookingResponse>(`/api/bookings/${bookingId}`),

  listForClient: (clientProfileId: number) =>
    api.get<BookingResponse[]>(`/api/bookings/client/${clientProfileId}`),

  listForCoach: (coachProfileId: number) =>
    api.get<BookingResponse[]>(`/api/bookings/coach/${coachProfileId}`),

  cancel: (bookingId: number) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/cancel`),

  coachCancel: (bookingId: number, coachProfileId: number) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/coach-cancel?coachProfileId=${coachProfileId}`),

  // No completedBy: the server stamps "COACH" and ignores anything sent, so
  // that "SYSTEM" was a lie in the type — only the auto-completion scheduler
  // marks a session SYSTEM, and it never goes through HTTP.
  complete: (bookingId: number) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/complete`),

  saveSessionNote: (bookingId: number, coachProfileId: number, noteText: string) =>
    api.put<SessionNoteResponse>(
      `/api/bookings/${bookingId}/session-note?coachProfileId=${coachProfileId}`, { noteText }),

  getSessionNote: (bookingId: number, coachProfileId: number) =>
    api.get<SessionNoteResponse>(`/api/bookings/${bookingId}/session-note?coachProfileId=${coachProfileId}`),

  listPendingAssignmentsForGym: (gymId: number) =>
    api.get<BookingResponse[]>(`/api/bookings/gym/${gymId}/pending-assignments`),

  confirmAssignment: (bookingId: number) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/confirm-assignment`),

  reassignCoach: (bookingId: number, coachProfileId: number) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/reassign-coach`, { coachProfileId }),
}
