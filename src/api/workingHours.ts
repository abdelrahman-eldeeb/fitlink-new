import { api } from './client'

export type DeliveryMode = 'IN_PERSON' | 'ONLINE'

export interface WorkingHoursResponse {
  id: number; dayOfWeek: string; startTime: string; endTime: string;
  /** Length of one generated slot. The last slot of a shift may be shorter. */
  slotDurationMinutes: number; maxClientsPerSlot: number;
  deliveryMode: DeliveryMode;
}

export interface WorkingDayEntry {
  dayOfWeek: string; startTime: string; endTime: string;
  slotDurationMinutes: number; maxClientsPerSlot: number;
  /** Online and in-person are separate schedules; they may not overlap. */
  deliveryMode: DeliveryMode;
}

export const workingHoursApi = {
  get: (coachProfileId: number) =>
    api.get<WorkingHoursResponse[]>(`/api/coaches/${coachProfileId}/working-hours`),

  set: (coachProfileId: number, days: WorkingDayEntry[]) =>
    api.put<WorkingHoursResponse[]>(`/api/coaches/${coachProfileId}/working-hours`, { days }),
}
