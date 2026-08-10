import { api } from './client'
import type { ClassScheduleResponse, CreateClassScheduleRequest, RegisterForClassRequest } from '../types'

export interface ClientClassRegistration {
  id: number
  classScheduleId: number
  className: string
  classDate: string   // "YYYY-MM-DD"
  startTime: string   // "HH:mm"
  endTime: string     // "HH:mm"
  gymName: string
  status: string      // "REGISTERED" | "CANCELLED"
  /** Coach who ran the class — the class rating credits them too. Null if unassigned. */
  coachProfileId: number | null
  coachName: string | null
  gymId: number
}

export interface ClassRegistrantResponse {
  registrationId: number
  clientProfileId: number
  clientFullName: string
  clientPhoneNumber: string | null
  status: string      // "REGISTERED" | "CANCELLED"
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

  register: (classScheduleId: number, req: RegisterForClassRequest) =>
    api.post<void>(`/api/classes/${classScheduleId}/registrations`, req),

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

  /** US-57d — classes this coach is assigned to (PENDING + ACCEPTED). */
  listForCoach: (coachProfileId: number) =>
    api.get<ClassScheduleResponse[]>(`/api/coaches/${coachProfileId}/classes`),

  acceptAssignment: (coachProfileId: number, classScheduleId: number) =>
    api.patch<ClassScheduleResponse>(
      `/api/coaches/${coachProfileId}/classes/${classScheduleId}/accept`),

  /** Declining unassigns the coach, so the class leaves their list entirely. */
  rejectAssignment: (coachProfileId: number, classScheduleId: number) =>
    api.patch<ClassScheduleResponse>(
      `/api/coaches/${coachProfileId}/classes/${classScheduleId}/reject`),

  listRegistrants: (classScheduleId: number) =>
    api.get<ClassRegistrantResponse[]>(`/api/classes/${classScheduleId}/registrations`),
}
