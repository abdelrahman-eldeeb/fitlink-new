import { api } from './client'
import { setNearby } from './nearby'
import type {
  CoachApplicationResponse,
  CoachProfileResponse,
  CreateGymAreaLinkRequest,
  CreateGymAreaRequest,
  GymAreaLinkResponse,
  GymAreaResponse,
  GymAttendanceChurnResponse,
  GymDirectoryEntry,
  GymPositionResponse,
  GymResponse,
  GymRevenueResponse,
  CreateGymPositionRequest,
  ReportPeriod,
  ReviewApplicationRequest,
  RegisterGymRequest,
  LocationRequest,
  NearbyParams,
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

  /** Sets what this coach keeps of each session price, 0-100. The backend
   *  stores the inverse (the gym's cut) as gymRevenueSharePercentage. */
  setCoachSessionShare: (gymId: number, coachProfileId: number, coachSharePercentage: number) =>
    api.patch<CoachProfileResponse>(
      `/api/gyms/${gymId}/coaches/${coachProfileId}/session-share`,
      { coachSharePercentage },
    ),

  updateGym: (gymId: number, req: UpdateGymRequest) =>
    api.patch<GymResponse>(`/api/gyms/${gymId}`, req),

  acknowledgeRejection: (gymId: number) =>
    api.patch<GymResponse>(`/api/gyms/${gymId}/acknowledge-rejection`),

  getByManagerId: (userId: number) =>
    api.get<GymResponse>(`/api/gyms/manager/${userId}`),

  search: (params: { search?: string; city?: string; classTypeId?: number | null; near?: NearbyParams | null }) => {
    const q = new URLSearchParams()
    if (params.search)      q.set('search', params.search)
    if (params.city)        q.set('city', params.city)
    if (params.classTypeId) q.set('classTypeId', String(params.classTypeId))
    setNearby(q, params.near)
    return api.get<GymResponse[]>(`/api/gyms/search?${q}`)
  },

  /** The gym's own fixed location — the pin on its profile. */
  updateLocation: (gymId: number, req: LocationRequest) =>
    api.put<GymResponse>(`/api/gyms/${gymId}/location`, req),

  /** The public, narrow list for signed-out coach sign-up. Signed-in screens
   *  keep search(), which is not public and carries far more. */
  directory: (search?: string) => {
    const q = new URLSearchParams()
    if (search) q.set('search', search)
    return api.get<GymDirectoryEntry[]>(`/api/gyms/directory?${q}`)
  },

  // ── positions ────────────────────────────────────────────────────────────

  createPosition: (gymId: number, req: CreateGymPositionRequest) =>
    api.post<GymPositionResponse>(`/api/gyms/${gymId}/positions`, req),

  listPositionsForGym: (gymId: number) =>
    api.get<GymPositionResponse[]>(`/api/gyms/${gymId}/positions`),

  searchOpenPositions: (params?: { city?: string; specialtyId?: number; minGymRating?: number }) => {
    const q = new URLSearchParams()
    if (params?.city)        q.set('city', params.city)
    if (params?.specialtyId) q.set('specialtyId', String(params.specialtyId))
    if (params?.minGymRating) q.set('minGymRating', String(params.minGymRating))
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

  closePosition: (positionId: number) =>
    api.patch<void>(`/api/positions/${positionId}/close`),

  listApplicationsForCoach: (coachProfileId: number) =>
    api.get<CoachApplicationResponse[]>(
      `/api/coaches/${coachProfileId}/applications`
    ),

  // ── reporting ─────────────────────────────────────────────────────────────

  getRevenue: (gymId: number, period: ReportPeriod) =>
    api.get<GymRevenueResponse>(`/api/gyms/${gymId}/revenue?period=${period}`),

  getAttendanceChurn: (gymId: number, period: ReportPeriod) =>
    api.get<GymAttendanceChurnResponse>(`/api/gyms/${gymId}/attendance-churn?period=${period}`),

  /** The PDF itself, fetched with the bearer header — see ExportPdfButton. */
  exportRevenue: (gymId: number, period: ReportPeriod) =>
    api.blob(`/api/gyms/${gymId}/revenue/export?period=${period}`),

  // ── 360 tour ──────────────────────────────────────────────────────────────

  listAreas: (gymId: number) =>
    api.get<GymAreaResponse[]>(`/api/gyms/${gymId}/areas`),

  addArea: (gymId: number, req: CreateGymAreaRequest) =>
    api.post<GymAreaResponse>(`/api/gyms/${gymId}/areas`, req),

  deleteArea: (gymId: number, areaId: number) =>
    api.delete<void>(`/api/gyms/${gymId}/areas/${areaId}`),

  addAreaLink: (gymId: number, areaId: number, req: CreateGymAreaLinkRequest) =>
    api.post<GymAreaLinkResponse>(`/api/gyms/${gymId}/areas/${areaId}/links`, req),

  deleteAreaLink: (gymId: number, areaId: number, linkId: number) =>
    api.delete<void>(`/api/gyms/${gymId}/areas/${areaId}/links/${linkId}`),
}
