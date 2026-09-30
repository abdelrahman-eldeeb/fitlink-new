import { api } from './client'
import { setNearby } from './nearby'
import type {
  TrainingHistoryEntry, CoachEarningsResponse, CoachOperationalStatsResponse, CoachProfileResponse, ReportPeriod, CoachCancellationStatusResponse, FlaggedCoachResponse, LocationRequest, NearbyParams } from '../types'

export const coachesApi = {
  getById: (coachProfileId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/${coachProfileId}`),

  getByUserId: (userId: number) =>
    api.get<CoachProfileResponse>(`/api/coaches/user/${userId}`),

  search: (params: {
    search?: string
    city?: string
    specialtyId?: number | null
    onlineOnly?: boolean
    minRating?: number | null
    availableOnly?: boolean
    near?: NearbyParams | null
  }) => {
    const q = new URLSearchParams()
    setNearby(q, params.near)
    if (params.search)      q.set('search', params.search)
    if (params.city)        q.set('city', params.city)
    if (params.specialtyId) q.set('specialtyId', String(params.specialtyId))
    if (params.onlineOnly)  q.set('onlineOnly', 'true')
    if (params.minRating != null) q.set('minRating', String(params.minRating))
    if (params.availableOnly)     q.set('availableOnly', 'true')
    return api.get<CoachProfileResponse[]>(`/api/coaches/search?${q}`)
  },

  recommend: (params: {
    clientProfileId: number
    minRating?: number | null
    availableOnly?: boolean
    search?: string
    city?: string
    specialtyId?: number | null
    onlineOnly?: boolean
    packageType?: 'SESSION_COUNT' | 'TIME_BASED' | 'INDIVIDUAL_SESSION' | null
    packageValue?: number | null
    packageMinPrice?: number | null
    packageMaxPrice?: number | null
    near?: NearbyParams | null
  }) => {
    const q = new URLSearchParams()
    q.set('clientProfileId', String(params.clientProfileId))
    if (params.minRating != null)   q.set('minRating', String(params.minRating))
    if (params.availableOnly)       q.set('availableOnly', 'true')
    if (params.search)              q.set('search', params.search)
    if (params.city)                q.set('city', params.city)
    if (params.specialtyId)         q.set('specialtyId', String(params.specialtyId))
    if (params.onlineOnly)          q.set('onlineOnly', 'true')
    if (params.packageType)         q.set('packageType', params.packageType)
    if (params.packageValue != null) q.set('packageValue', String(params.packageValue))
    if (params.packageMinPrice != null) q.set('packageMinPrice', String(params.packageMinPrice))
    if (params.packageMaxPrice != null) q.set('packageMaxPrice', String(params.packageMaxPrice))
    setNearby(q, params.near)
    return api.get<CoachProfileResponse[]>(`/api/coaches/recommended?${q}`)
  },

  /** The coach's own fixed location — the pin on their profile. */
  updateLocation: (coachProfileId: number, req: LocationRequest) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/location`, req),

  updateSpecialties: (coachProfileId: number, specialtyIds: number[]) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/specialties`, {
      specialtyIds,
    }),

  updateProfile: (coachProfileId: number, req: {
    bio: string | null
    experienceDescription: string | null
    city: string | null
    blockJobOffers: boolean
    minNoticeHours?: number | null
    /** Replace-all. Omit to leave the existing history untouched — the photo
     *  upload path relies on that. Experience years is derived from it. */
    trainingHistory?: TrainingHistoryEntry[]
    /** Omitted leaves the existing photo alone; the backend only writes it
     *  when present, so the profile form can't wipe it. */
    photoImage?: string | null
  }) =>
    api.put<CoachProfileResponse>(`/api/coaches/${coachProfileId}/profile`, req),

  acknowledgeRejection: (coachProfileId: number) =>
    api.patch<CoachProfileResponse>(`/api/coaches/${coachProfileId}/acknowledge-rejection`),

  getEarnings: (coachProfileId: number, period: ReportPeriod) =>
    api.get<CoachEarningsResponse>(`/api/coaches/${coachProfileId}/earnings?period=${period}`),

  getOperationalStats: (coachProfileId: number, period: ReportPeriod) =>
    api.get<CoachOperationalStatsResponse>(`/api/coaches/${coachProfileId}/operational-stats?period=${period}`),

  /** The PDF itself, fetched with the bearer header — see ExportPdfButton. */
  exportEarnings: (coachProfileId: number, period: ReportPeriod) =>
    api.blob(`/api/coaches/${coachProfileId}/earnings/export?period=${period}`),

  getCancellationStatus: (coachProfileId: number) =>
    api.get<CoachCancellationStatusResponse>(`/api/coaches/${coachProfileId}/cancellation-status`),

  listFlagged: () =>
    api.get<FlaggedCoachResponse[]>('/api/admin/coaches/flagged'),
}
