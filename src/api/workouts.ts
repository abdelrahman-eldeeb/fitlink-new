import { api } from './client'
import type {
  ApplyTemplateRequest,
  CreateTemplateRequest,
  CreateWorkoutPlanRequest,
  TemplateResponse,
  WorkoutPlanResponse,
} from '../types'

export const workoutsApi = {
  createPlan: (coachProfileId: number, req: CreateWorkoutPlanRequest) =>
    api.post<WorkoutPlanResponse>(`/api/coaches/${coachProfileId}/workout-plans`, req),

  getActivePlan: (clientProfileId: number) =>
    api.get<WorkoutPlanResponse>(`/api/clients/${clientProfileId}/workout-plans/active`),

  deactivatePlan: (planId: number) => api.patch<void>(`/api/workout-plans/${planId}/deactivate`),

  createTemplate: (coachProfileId: number, req: CreateTemplateRequest) =>
    api.post<TemplateResponse>(`/api/coaches/${coachProfileId}/workout-templates`, req),

  listTemplates: (coachProfileId: number) =>
    api.get<TemplateResponse[]>(`/api/coaches/${coachProfileId}/workout-templates`),

  applyTemplate: (coachProfileId: number, req: ApplyTemplateRequest) =>
    api.post<WorkoutPlanResponse>(`/api/coaches/${coachProfileId}/workout-templates/apply`, req),
}
