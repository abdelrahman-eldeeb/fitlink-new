import { api } from './client'

export interface WorkingHoursResponse {
  id: number; dayOfWeek: string; startTime: string; endTime: string;
  slotsPerHour: number; maxClientsPerSlot: number;
}

export interface WorkingDayEntry {
  dayOfWeek: string; startTime: string; endTime: string;
  slotsPerHour: number; maxClientsPerSlot: number;
}

export const workingHoursApi = {
  get: (coachProfileId: number) =>
    api.get<WorkingHoursResponse[]>(`/api/coaches/${coachProfileId}/working-hours`),

  set: (coachProfileId: number, days: WorkingDayEntry[]) =>
    api.put<WorkingHoursResponse[]>(`/api/coaches/${coachProfileId}/working-hours`, { days }),
}
