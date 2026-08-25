import { api } from './client'
import type {
  CreateDietPlanRequestRequest,
  CreateDietTemplateRequest,
  DietDayResponse,
  DietPlanRequestResponse,
  DietPlanResponse,
  DietTemplateResponse,
  SaveCoachDietPlanRequest,
  SaveOwnDietPlanRequest,
} from '../types'

export const nutritionApi = {
  // ── client ────────────────────────────────────────────────────────────

  /** Every day the client has a plan for. Bucketed client-side off the
   *  server's `bucket` field — one call feeds all three tabs. */
  listPlans: (clientProfileId: number) =>
    api.get<DietPlanResponse[]>(`/api/clients/${clientProfileId}/diet/plans`),

  /** One day: what's on it, what's outstanding, and whether a coach plan can
   *  be asked for. `planDate` is an ISO date (YYYY-MM-DD). */
  getDay: (clientProfileId: number, planDate: string) =>
    api.get<DietDayResponse>(`/api/clients/${clientProfileId}/diet/days/${planDate}`),

  saveOwnPlan: (clientProfileId: number, planDate: string, req: SaveOwnDietPlanRequest) =>
    api.put<DietPlanResponse>(
      `/api/clients/${clientProfileId}/diet/days/${planDate}/log`, req),

  markCompleted: (clientProfileId: number, planId: number) =>
    api.patch<DietPlanResponse>(
      `/api/clients/${clientProfileId}/diet/plans/${planId}/complete`, {}),

  deleteOwnPlan: (clientProfileId: number, planId: number) =>
    api.delete<void>(`/api/clients/${clientProfileId}/diet/plans/${planId}`),

  /** Copy an unused day's food onto a free future day. */
  reuse: (clientProfileId: number, planId: number, targetDate: string) =>
    api.post<DietPlanResponse>(
      `/api/clients/${clientProfileId}/diet/plans/${planId}/reuse`, { targetDate }),

  listRequests: (clientProfileId: number) =>
    api.get<DietPlanRequestResponse[]>(`/api/clients/${clientProfileId}/diet/requests`),

  requestCoachPlan: (clientProfileId: number, req: CreateDietPlanRequestRequest) =>
    api.post<DietPlanRequestResponse>(`/api/clients/${clientProfileId}/diet/requests`, req),

  cancelRequest: (clientProfileId: number, requestId: number) =>
    api.delete<void>(`/api/clients/${clientProfileId}/diet/requests/${requestId}`),

  // ── coach ─────────────────────────────────────────────────────────────

  listCoachRequests: (coachProfileId: number, pendingOnly = false) =>
    api.get<DietPlanRequestResponse[]>(
      `/api/coaches/${coachProfileId}/diet/requests?pendingOnly=${pendingOnly}`),

  listCoachPlans: (coachProfileId: number, clientProfileId?: number) =>
    api.get<DietPlanResponse[]>(
      `/api/coaches/${coachProfileId}/diet/plans`
      + (clientProfileId ? `?clientProfileId=${clientProfileId}` : '')),

  /** Write or rewrite one client-day. Fulfils that day's open request, if any,
   *  so answering a request and writing unprompted are the same call. */
  saveCoachPlan: (coachProfileId: number, req: SaveCoachDietPlanRequest) =>
    api.put<DietPlanResponse>(`/api/coaches/${coachProfileId}/diet/plans`, req),

  declineRequest: (coachProfileId: number, requestId: number, reason: string) =>
    api.patch<DietPlanRequestResponse>(
      `/api/coaches/${coachProfileId}/diet/requests/${requestId}/decline`, { reason }),

  // ── coach templates ───────────────────────────────────────────────────
  // Reusable days with no client and no date. There is no "apply" call:
  // the screen loads a template's food into the plan editor and saves
  // through saveCoachPlan, so the certificate/package/day rules are
  // enforced in one place rather than restated on a second write path.

  listTemplates: (coachProfileId: number) =>
    api.get<DietTemplateResponse[]>(`/api/coaches/${coachProfileId}/diet-templates`),

  createTemplate: (coachProfileId: number, req: CreateDietTemplateRequest) =>
    api.post<DietTemplateResponse>(`/api/coaches/${coachProfileId}/diet-templates`, req),

  updateTemplate: (coachProfileId: number, templateId: number, req: CreateDietTemplateRequest) =>
    api.put<DietTemplateResponse>(
      `/api/coaches/${coachProfileId}/diet-templates/${templateId}`, req),

  deleteTemplate: (coachProfileId: number, templateId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/diet-templates/${templateId}`),
}
