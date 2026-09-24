import { api } from './client'
import type {
  BookingLifecycleStatus, ClassScheduleResponse, CreateClassScheduleRequest, ExternalClientRequest,
  RegisterForClassRequest,
} from '../types'

export interface ClientClassRegistration {
  id: number
  classScheduleId: number
  className: string
  classDate: string   // "YYYY-MM-DD"
  startTime: string   // "HH:mm"
  endTime: string     // "HH:mm"
  gymName: string
  status: string      // stored: "REGISTERED" | "COMPLETED"
  /** Coach who ran the class — the class rating credits them too. Null if unassigned. */
  coachProfileId: number | null
  coachName: string | null
  gymId: number
  /** "PENDING" | "CONFIRMED" | "REJECTED" — an unconfirmed cash place can't be
   *  rated, so the rating prompt waits for the gym to settle it. */
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED'
  /** The server's lifecycle status, the same as a session's: UPCOMING,
   *  ACTIVE, ATTENDED (scanned) or COMPLETED (the coach marked it). Cancelled
   *  and no-show places are never sent. */
  lifecycleStatus: BookingLifecycleStatus
  attendedAt?: string | null
}

export interface ClassRegistrantResponse {
  registrationId: number
  /** Null for an EXTERNAL attendee, who has no FitLink account. */
  clientProfileId: number | null
  /** The FitLink client's name, or the name the gym typed. */
  clientFullName: string
  /** Null once the place is cancelled. */
  clientPhoneNumber: string | null
  status: string      // stored: "REGISTERED" | "COMPLETED"
  /** Whether the caller's link to this client's profile will open. For the
   *  gym, once the place is completed (or the client is the gym's through
   *  something else); for the coach teaching the class, while the place is
   *  live or completed. */
  clientProfileReachable?: boolean | null
  /** UPCOMING | ACTIVE | ATTENDED | COMPLETED — Mark as completed is offered
   *  on ATTENDED only. Cancelled and no-show places are never sent. */
  lifecycleStatus: BookingLifecycleStatus
  attendedAt?: string | null
  /** FITLINK, or EXTERNAL: added by the gym for someone who booked directly. */
  bookingSource?: 'FITLINK' | 'EXTERNAL'
  clientType?: 'FITLINK' | 'EXTERNAL'
}

export const schedulesApi = {
  createClass: (gymId: number, req: CreateClassScheduleRequest) =>
    api.post<ClassScheduleResponse>(`/api/gyms/${gymId}/classes`, req),

  /** Upcoming active classes across every gym — the client's browse feed. */
  listUpcomingAcrossGyms: (limit = 12) =>
    api.get<ClassScheduleResponse[]>(`/api/classes?limit=${limit}`),

  listUpcoming: (gymId: number, fromDate?: string) =>
    api.get<ClassScheduleResponse[]>(
      `/api/gyms/${gymId}/classes${fromDate ? `?fromDate=${fromDate}` : ''}`
    ),

  getById: (classScheduleId: number) =>
    api.get<ClassScheduleResponse>(`/api/classes/${classScheduleId}`),

  register: (classScheduleId: number, req: RegisterForClassRequest, idempotencyKey: string) =>
    api.postIdempotent<void>(`/api/classes/${classScheduleId}/registrations`, idempotencyKey, req),

  cancelRegistration: (classScheduleId: number, clientProfileId: number) =>
    api.delete<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}`),

  updateTotalSlots: (classScheduleId: number, totalSlots: number) =>
    api.patch<ClassScheduleResponse>(`/api/classes/${classScheduleId}/slots?totalSlots=${totalSlots}`),

  deactivate: (gymId: number, classScheduleId: number) =>
    api.patch<ClassScheduleResponse>(`/api/gyms/${gymId}/classes/${classScheduleId}/deactivate`),

  markCompleted: (gymId: number, classScheduleId: number) =>
    api.patch<void>(`/api/gyms/${gymId}/classes/${classScheduleId}/complete`),

  getClientRegistrations: (clientProfileId: number) =>
    api.get<ClientClassRegistration[]>(`/api/clients/${clientProfileId}/class-registrations`),

  /** Classes this gym has already run. */
  listCompleted: (gymId: number) =>
    api.get<ClassScheduleResponse[]>(`/api/gyms/${gymId}/classes/completed`),

  /** Assign, reassign or (null) unassign the coach running a class. */
  assignCoach: (gymId: number, classScheduleId: number, coachProfileId: number | null) =>
    api.patch<ClassScheduleResponse>(
      `/api/gyms/${gymId}/classes/${classScheduleId}/assign-coach`, { coachProfileId }),

  /** US-57d — classes this coach is assigned to. Assignment is immediate, so
   *  there is no accept/reject pair to go with this. */
  listForCoach: (coachProfileId: number) =>
    api.get<ClassScheduleResponse[]>(`/api/coaches/${coachProfileId}/classes`),

  listRegistrants: (classScheduleId: number) =>
    api.get<ClassRegistrantResponse[]>(`/api/classes/${classScheduleId}/registrations`),

  /** phase_bq — the gym gives a place to someone who booked with it directly:
   *  a name and a phone, nothing else. Takes one place from the class. */
  addExternalAttendee: (gymId: number, classScheduleId: number, req: ExternalClientRequest) =>
    api.post<{ registrationId: number }>(
      `/api/gyms/${gymId}/classes/${classScheduleId}/external-registrations`, req),

  updateExternalAttendee: (gymId: number, classScheduleId: number, registrationId: number,
                           req: ExternalClientRequest) =>
    api.patch<void>(
      `/api/gyms/${gymId}/classes/${classScheduleId}/external-registrations/${registrationId}`, req),

  /** Any time, no fee or refund: the place goes back to the class. */
  cancelExternalAttendee: (gymId: number, classScheduleId: number, registrationId: number) =>
    api.patch<void>(
      `/api/gyms/${gymId}/classes/${classScheduleId}/external-registrations/${registrationId}/cancel`),
}
