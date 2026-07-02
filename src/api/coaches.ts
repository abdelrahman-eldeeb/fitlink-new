import { api } from './client'
import type { CoachProfileResponse, UpdateCoachSpecialtiesRequest } from '../types'

export const coachesApi = {
  search: (params: { city?: string; onlineOnly?: boolean; specialtyId?: number }) => {
    const qs = new URLSearchParams()
    if (params.city) qs.set('city', params.city)
    if (params.onlineOnly !== undefined) qs.set('onlineOnly', String(params.onlineOnly))
    if (params.specialtyId) qs.set('specialtyId', String(params.specialtyId))
    return api.get<CoachProfileResponse[]>(`/api/coaches/search?${qs.toString()}`)
  },

  getById: (coachProfileId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/${coachProfileId}`),

  getByUserId: (userId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/by-user/${userId}`),

  updateSpecialties: (coachProfileId: number, req: UpdateCoachSpecialtiesRequest) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/specialties`, req),

  acknowledgeRejection: (coachProfileId: number) =>
    api.patch<CoachProfileResponse>(`/api/coaches/${coachProfileId}/acknowledge-rejection`),
}
