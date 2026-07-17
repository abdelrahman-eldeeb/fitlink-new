import { api } from './client'
import type { CoachProfileResponse, GymResponse, DisputeResponse, UserResponse } from '../types'

// ── Admin approval ────────────────────────────────────────────────────────────

export const adminApi = {
  listAllUsers: () =>
    api.get<UserResponse[]>('/api/admin/users'),

  listPendingCoaches: () =>
    api.get<CoachProfileResponse[]>('/api/admin/coaches/pending'),

  approveCoach: (id: number) =>
    api.post<CoachProfileResponse>(`/api/admin/coaches/${id}/approve`),

  rejectCoach: (id: number, req: { reason: string }) =>
    api.post<CoachProfileResponse>(`/api/admin/coaches/${id}/reject`, req),

  setGymRevenueShare: (coachId: number, percentage: number) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${coachId}/revenue-share`, { percentage }),

  listPendingGyms: () =>
    api.get<GymResponse[]>('/api/admin/gyms/pending'),

  approveGym: (id: number) =>
    api.post<GymResponse>(`/api/admin/gyms/${id}/approve`),

  rejectGym: (id: number, req: { reason: string }) =>
    api.post<GymResponse>(`/api/admin/gyms/${id}/reject`, req),
}

// ── Disputes ──────────────────────────────────────────────────────────────────

export const disputesApi = {
  getByBookingId: (bookingId: number) =>
    api.get<DisputeResponse>(`/api/bookings/${bookingId}/dispute`),

  getByClassRegId: (classRegId: number) =>
    api.get<DisputeResponse>(`/api/class-registrations/${classRegId}/dispute`),

  raise: (req: {
    bookingId?: number | null
    classRegistrationId?: number | null
    raisedByUserId: number
    reason: string
  }) => {
    if (req.classRegistrationId) {
      return api.post<DisputeResponse>(
        `/api/class-registrations/${req.classRegistrationId}/dispute`,
        { raisedByUserId: req.raisedByUserId, reason: req.reason }
      )
    }
    return api.post<DisputeResponse>(
      `/api/bookings/${req.bookingId}/dispute`,
      { raisedByUserId: req.raisedByUserId, reason: req.reason }
    )
  },

  resolve: (disputeId: number, resolutionNotes: string, refundIssued: boolean) =>
    api.patch<DisputeResponse>(`/api/admin/disputes/${disputeId}/resolve`, {
      resolutionNotes, refundIssued,
    }),

  listOpen: () =>
    api.get<DisputeResponse[]>('/api/disputes/open'),
}