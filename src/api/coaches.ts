import { api } from './client'
import type { CoachProfileResponse } from '../types'

export const coachesApi = {
  getById: (coachProfileId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/${coachProfileId}`),

  getByUserId: (userId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/user/${userId}`),

  search: (params: {
    search?: string
    specialtyId?: number | null
    onlineOnly?: boolean
  }) => {
    const q = new URLSearchParams()
    if (params.search)      q.set('search', params.search)
    if (params.specialtyId) q.set('specialtyId', String(params.specialtyId))
    if (params.onlineOnly)  q.set('onlineOnly', 'true')
    return api.get<CoachProfileResponse[]>(`/api/coaches/search?${q}`)
  },

  updateSpecialties: (coachProfileId: number, specialtyIds: number[]) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/specialties`, {
      specialtyIds,
    }),

  updateProfile: (coachProfileId: number, req: {
    bio: string | null
    experienceYears: number | null
    experienceDescription: string | null
    city: string | null
  }) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/profile`, req),

  acknowledgeRejection: (coachProfileId: number) =>
    api.patch<CoachProfileResponse>(`/api/coaches/${coachProfileId}/acknowledge-rejection`),
}
