import { api } from './client'
import type {
  CoachProfileResponse,
  DisputeResponse,
  GymResponse,
  RaiseDisputeRequest,
  RejectRequest,
  ResolveDisputeRequest,
  SetGymRevenueShareRequest,
  UserResponse,
} from '../types'

export const adminApi = {
  listAllUsers: () => api.get<UserResponse[]>('/api/admin/users'),

  listPendingCoaches: () => api.get<CoachProfileResponse[]>('/api/admin/coaches/pending'),
  approveCoach: (coachProfileId: number) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${coachProfileId}/approve`),
  rejectCoach: (coachProfileId: number, req: RejectRequest) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${coachProfileId}/reject`, req),
  setGymRevenueShare: (coachProfileId: number, req: SetGymRevenueShareRequest) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${coachProfileId}/gym-revenue-share`, req),

  listPendingGyms: () => api.get<GymResponse[]>('/api/admin/gyms/pending'),
  approveGym: (gymId: number) =>
    api.patch<GymResponse>(`/api/admin/gyms/${gymId}/approve`),
  rejectGym: (gymId: number, req: RejectRequest) =>
    api.patch<GymResponse>(`/api/admin/gyms/${gymId}/reject`, req),
}

export const disputesApi = {
  raise: (req: RaiseDisputeRequest) =>
    api.post<DisputeResponse>('/api/disputes', req),

  resolve: (disputeId: number, req: ResolveDisputeRequest) =>
    api.patch<DisputeResponse>(`/api/disputes/${disputeId}/resolve`, req),

  listOpen: () =>
    api.get<DisputeResponse[]>('/api/disputes/open'),

  // Used by MyBookings to show resolution status.
  // Returns 404 (ApiError) if no dispute exists for this booking — callers
  // should catch or use Promise.allSettled, not treat it as an error.
  getByBookingId: (bookingId: number) =>
    api.get<DisputeResponse>(`/api/disputes/booking/${bookingId}`),
}
