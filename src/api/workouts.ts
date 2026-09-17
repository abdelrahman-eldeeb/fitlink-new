import { api } from './client'
import type {
  ApplyTemplateRequest,
  CreateTemplateRequest,
  CreateWorkoutPlanRequest,
  SubmitWorkoutLogRequest,
  TemplateResponse,
  WorkoutLogResponse,
  WorkoutPlanResponse,
} from '../types'

export const workoutsApi = {
  assignPlan: (coachProfileId: number, bookingId: number, req: CreateWorkoutPlanRequest) =>
    api.put<WorkoutPlanResponse>(`/api/coaches/${coachProfileId}/bookings/${bookingId}/workout-plan`, req),

  getPlanForBooking: (bookingId: number) =>
    api.get<WorkoutPlanResponse>(`/api/bookings/${bookingId}/workout-plan`),

  createTemplate: (coachProfileId: number, req: CreateTemplateRequest) =>
    api.post<TemplateResponse>(`/api/coaches/${coachProfileId}/workout-templates`, req),

  listTemplates: (coachProfileId: number) =>
    api.get<TemplateResponse[]>(`/api/coaches/${coachProfileId}/workout-templates`),

  deleteTemplate: (coachProfileId: number, templateId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/workout-templates/${templateId}`),

  applyTemplate:(coachProfileId: number, bookingId: number, req: ApplyTemplateRequest) =>
    api.post<WorkoutPlanResponse>(
      `/api/coaches/${coachProfileId}/bookings/${bookingId}/workout-plan/apply-template`, req),

  submitLog: (clientProfileId: number, bookingId: number, req: SubmitWorkoutLogRequest) =>
    api.put<WorkoutLogResponse>(`/api/clients/${clientProfileId}/bookings/${bookingId}/workout-log`, req),

  getLogForBooking: (bookingId: number) =>
    api.get<WorkoutLogResponse>(`/api/bookings/${bookingId}/workout-log`),
}
