import { api } from './client'
import type {
  CoachApplicationResponse,
  CreateGymPositionRequest,
  GymPositionResponse,
  GymResponse,
  RegisterGymRequest,
  ReviewApplicationRequest,
  UpdateGymRequest,
} from '../types'

export const gymsApi = {
  register: (req: RegisterGymRequest) => api.post<GymResponse>('/api/gyms/register', req),

  getById: (gymId: number) => api.get<GymResponse>(`/api/gyms/${gymId}`),

  getByManagerId: (managerId: number) => api.get<GymResponse>(`/api/gyms/by-manager/${managerId}`),

  updateGym: (gymId: number, req: UpdateGymRequest) => api.patch<GymResponse>(`/api/gyms/${gymId}`, req),

  acknowledgeRejection: (gymId: number) =>
    api.patch<GymResponse>(`/api/gyms/${gymId}/acknowledge-rejection`),

  searchByCity: (city: string) => api.get<GymResponse[]>(`/api/gyms/search?city=${encodeURIComponent(city)}`),

  createPosition: (gymId: number, req: CreateGymPositionRequest) =>
    api.post<GymPositionResponse>(`/api/gyms/${gymId}/positions`, req),

  listPositionsForGym: (gymId: number) => api.get<GymPositionResponse[]>(`/api/gyms/${gymId}/positions`),

  // US-03b - real search, not a flat list: both filters optional.
  searchOpenPositions: (params: { city?: string; specialtyId?: number }) => {
    const qs = new URLSearchParams()
    if (params.city) qs.set('city', params.city)
    if (params.specialtyId) qs.set('specialtyId', String(params.specialtyId))
    return api.get<GymPositionResponse[]>(`/api/positions/open?${qs.toString()}`)
  },

  closePosition: (positionId: number) => api.patch<void>(`/api/positions/${positionId}/close`),

  applyToPosition: (positionId: number, coachProfileId: number) =>
    api.post<CoachApplicationResponse>(`/api/positions/${positionId}/applications?coachProfileId=${coachProfileId}`),

  reviewApplication: (applicationId: number, req: ReviewApplicationRequest) =>
    api.patch<CoachApplicationResponse>(`/api/applications/${applicationId}/review`, req),

  listApplicationsForPosition: (positionId: number) =>
    api.get<CoachApplicationResponse[]>(`/api/positions/${positionId}/applications`),

  listApplicationsForCoach: (coachProfileId: number) =>
    api.get<CoachApplicationResponse[]>(`/api/coaches/${coachProfileId}/applications`),
}
