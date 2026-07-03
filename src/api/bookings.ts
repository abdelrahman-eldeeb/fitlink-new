import { api } from './client'
import type {
  AttachCalendarEventRequest,
  AvailabilitySlotResponse,
  BookingResponse,
  CreateAvailabilitySlotRequest,
  CreateBookingRequest,
} from '../types'

export const bookingsApi = {
  // Used by coaches to manually add one-off slots outside working hours.
  createSlot: (coachProfileId: number, req: CreateAvailabilitySlotRequest) =>
    api.post<AvailabilitySlotResponse>(`/api/coaches/${coachProfileId}/availability`, req),

  // Used by clients browsing a coach's calendar.
  // fromDate defaults to today so we never show past slots.
  listOpenSlots: (coachProfileId: number, fromDate?: string) => {
    const today = fromDate ?? new Date().toISOString().slice(0, 10)
    return api.get<AvailabilitySlotResponse[]>(
      `/api/coaches/${coachProfileId}/availability?fromDate=${today}`
    )
  },

  createBooking: (req: CreateBookingRequest) =>
    api.post<BookingResponse>('/api/bookings', req),

  attachCalendarEvent: (bookingId: number, req: AttachCalendarEventRequest) =>
    api.patch<BookingResponse>(`/api/bookings/${bookingId}/calendar-event`, req),

  getById: (bookingId: number) =>
    api.get<BookingResponse>(`/api/bookings/${bookingId}`),

  listForClient: (clientProfileId: number) =>
    api.get<BookingResponse[]>(`/api/bookings/client/${clientProfileId}`),

  listForCoach: (coachProfileId: number) =>
    api.get<BookingResponse[]>(`/api/bookings/coach/${coachProfileId}`),
}
