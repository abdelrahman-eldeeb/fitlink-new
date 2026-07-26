import { api } from './client'
import type {
  CoachApplicationResponse,
  CoachProfileResponse,
  GymPositionResponse,
  GymResponse,
  CreateGymPositionRequest,
  ReviewApplicationRequest,
  RegisterGymRequest,
  UpdateGymRequest,
} from '../types'

export const gymsApi = {
  register: (req: RegisterGymRequest) =>
    api.post<GymResponse>('/api/gyms/register', req),

  getById: (gymId: number) =>
    api.get<GymResponse>(`/api/gyms/${gymId}`),

  listAffiliatedCoaches: (gymId: number) =>
    api.get<CoachProfileResponse[]>(`/api/gyms/${gymId}/coaches`),

  removeCoach: (gymId: number, coachProfileId: number) =>
    api.patch<CoachProfileResponse>(`/api/gyms/${gymId}/coaches/${coachProfileId}/remove`),

  updateGym: (gymId: number, req: UpdateGymRequest) =>
    api.patch<GymResponse>(`/api/gyms/${gymId}`, req),

  acknowledgeRejection: (gymId: number) =>
    api.patch<GymResponse>(`/api/gyms/${gymId}/acknowledge-rejection`),

  getByManagerId: (userId: number) =>
    api.get<GymResponse>(`/api/gyms/manager/${userId}`),

  search: (search = '') =>
    api.get<GymResponse[]>(`/api/gyms/search?search=${encodeURIComponent(search)}`),

  // ── positions ────────────────────────────────────────────────────────────

  createPosition: (gymId: number, req: CreateGymPositionRequest) =>
    api.post<GymPositionResponse>(`/api/gyms/${gymId}/positions`, req),

  listPositionsForGym: (gymId: number) =>
    api.get<GymPositionResponse[]>(`/api/gyms/${gymId}/positions`),

  searchOpenPositions: (params?: { city?: string; specialtyId?: number }) => {
    const q = new URLSearchParams()
    if (params?.city)        q.set('city', params.city)
    if (params?.specialtyId) q.set('specialtyId', String(params.specialtyId))
    return api.get<GymPositionResponse[]>(`/api/positions/open?${q}`)
  },

  listApplicationsForPosition: (gymPositionId: number) =>
    api.get<CoachApplicationResponse[]>(
      `/api/positions/${gymPositionId}/applications`
    ),

  applyToPosition: (gymPositionId: number, coachProfileId: number) =>
    api.post<CoachApplicationResponse>(
      `/api/positions/${gymPositionId}/applications?coachProfileId=${coachProfileId}`
    ),

  reviewApplication: (applicationId: number, req: ReviewApplicationRequest) =>
    api.patch<CoachApplicationResponse>(
      `/api/applications/${applicationId}/review`,
      req
    ),

  listApplicationsForCoach: (coachProfileId: number) =>
    api.get<CoachApplicationResponse[]>(
      `/api/coaches/${coachProfileId}/applications`
    ),

  // ── coach browsing (gym side) ─────────────────────────────────────────────

  searchCoachProfiles: (params?: { search?: string; specialtyId?: number }) => {
    const q = new URLSearchParams()
    if (params?.search)      q.set('search', params.search)
    if (params?.specialtyId) q.set('specialtyId', String(params.specialtyId))
    return api.get<CoachProfileResponse[]>(`/api/coaches/search?${q}`)
  },
}
