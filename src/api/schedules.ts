import { api } from './client'
import type { ClassScheduleResponse, CreateClassScheduleRequest, RegisterForClassRequest } from '../types'

export const schedulesApi = {
  createClass: (gymId: number, req: CreateClassScheduleRequest) =>
    api.post<ClassScheduleResponse>(`/api/gyms/${gymId}/classes`, req),

  listUpcoming: (gymId: number, fromDate?: string) =>
    api.get<ClassScheduleResponse[]>(`/api/gyms/${gymId}/classes${fromDate ? `?fromDate=${fromDate}` : ''}`),

  getById: (classScheduleId: number) => api.get<ClassScheduleResponse>(`/api/classes/${classScheduleId}`),

  register: (classScheduleId: number, req: RegisterForClassRequest) =>
    api.post<void>(`/api/classes/${classScheduleId}/registrations`, req),

  cancel: (classScheduleId: number, clientProfileId: number) =>
    api.delete<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}`),

  updateTotalSlots: (classScheduleId: number, totalSlots: number) =>
    api.patch<ClassScheduleResponse>(`/api/classes/${classScheduleId}/slots?totalSlots=${totalSlots}`),
}
