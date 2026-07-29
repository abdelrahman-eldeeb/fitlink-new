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

  getClientRegistrations: (clientProfileId: number) =>
    api.get<ClientClassRegistration[]>(`/api/clients/${clientProfileId}/class-registrations`),

  listRegistrants: (classScheduleId: number) =>
    api.get<ClassRegistrantResponse[]>(`/api/classes/${classScheduleId}/registrations`),
}
