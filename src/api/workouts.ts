import { api } from './client'
import type {
  ApplyTemplateRequest,
  CreateTemplateRequest,
  CreateWorkoutPlanRequest,
  TemplateResponse,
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

  applyTemplate: (coachProfileId: number, bookingId: number, req: ApplyTemplateRequest) =>
    api.post<WorkoutPlanResponse>(
      `/api/coaches/${coachProfileId}/bookings/${bookingId}/workout-plan/apply-template`, req),
}
