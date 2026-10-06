import { api } from './client'
import type {
  CoachProfileResponse, GymResponse, DisputeResponse, UserResponse,
  SuspendUserRequest, ModeratedReviewResponse, ReviewType, AdminAppealResponse, AppealResponse, RespondAppealRequest,
  AdminPlatformMetricsResponse, TopPerformersResponse, ReportPeriod,
} from '../types'

// ── Admin approval ────────────────────────────────────────────────────────────

export const adminApi = {
  listAllUsers: () =>
    api.get<UserResponse[]>('/api/admin/users'),

  listPendingCoaches: () =>
    api.get<CoachProfileResponse[]>('/api/admin/coaches/pending'),

  /** One coach's national ID, for the admin reviewing them — in no list or
   *  profile response. Null for coaches who signed up before it was asked. */
  coachNationalId: (id: number) =>
    api.get<{ coachProfileId: number; nationalId: string | null }>(`/api/admin/coaches/${id}/national-id`),

  approveCoach: (id: number) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${id}/approve`),

  rejectCoach: (id: number, req: { reason: string }) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${id}/reject`, req),

  setGymRevenueShare: (coachId: number, percentage: number) =>
    api.patch<CoachProfileResponse>(`/api/admin/coaches/${coachId}/gym-revenue-share`, { percentage }),

  listPendingGyms: () =>
    api.get<GymResponse[]>('/api/admin/gyms/pending'),

  approveGym: (id: number) =>
    api.patch<GymResponse>(`/api/admin/gyms/${id}/approve`),

  rejectGym: (id: number, req: { reason: string }) =>
    api.patch<GymResponse>(`/api/admin/gyms/${id}/reject`, req),

  setUserStatus: (userId: number, status: 'ACTIVE' | 'SUSPENDED') =>
    api.patch<UserResponse>(`/api/admin/users/${userId}/status`, { status }),

  suspendUser: (userId: number, req: SuspendUserRequest) =>
    api.patch<UserResponse>(`/api/admin/users/${userId}/suspend`, req),
}

// ── Platform reporting (US-32a/US-32b) ──────────────────────────────────────

export const adminReportingApi = {
  getMetrics: (period: ReportPeriod) =>
    api.get<AdminPlatformMetricsResponse>(`/api/admin/metrics?period=${period}`),

  getTopPerformers: () =>
    api.get<TopPerformersResponse>('/api/admin/top-performers'),
}

// ── Review moderation (US-34) ──────────────────────────────────────────────

export const reviewModerationApi = {
  listPending: () =>
    api.get<ModeratedReviewResponse[]>('/api/admin/reviews/pending'),

  approve: (reviewType: ReviewType, id: number) =>
    api.patch<void>(`/api/admin/reviews/${reviewType}/${id}/approve`),

  reject: (reviewType: ReviewType, id: number) =>
    api.patch<void>(`/api/admin/reviews/${reviewType}/${id}/reject`),
}

// ── Suspension appeals (US-36) ──────────────────────────────────────────────
// The account side (sending one, reading the reply) is authApi's — it is called
// from a suspended session, which reaches only /api/auth calls.

export const appealsApi = {
  listPending: () =>
    api.get<AdminAppealResponse[]>('/api/admin/appeals'),

  respond: (appealId: number, req: RespondAppealRequest) =>
    api.patch<AppealResponse>(`/api/admin/appeals/${appealId}/respond`, req),
}

// ── Disputes ──────────────────────────────────────────────────────────────────

export const disputesApi = {
  /** Everything this user has reported, newest first — the client's Reported
   *  sessions screen. Keyed by userId, matching who the dispute records as
   *  having raised it. */
  listForUser: (userId: number) =>
    api.get<DisputeResponse[]>(`/api/users/${userId}/disputes`),

  getByBookingId: (bookingId: number) =>
    api.get<DisputeResponse>(`/api/disputes/booking/${bookingId}`),

  getByClassRegId: (classRegId: number) =>
    api.get<DisputeResponse>(`/api/class-registrations/${classRegId}/dispute`),

  getByClientPackageId: (clientPackageId: number) =>
    api.get<DisputeResponse>(`/api/client-packages/${clientPackageId}/dispute`),

  getByClientMembershipId: (clientMembershipId: number) =>
    api.get<DisputeResponse>(`/api/client-memberships/${clientMembershipId}/dispute`),

  /** One entry point for all four kinds. The target id picks the route; the
   *  body carries only why. Who raised it is the signed-in client — the server
   *  takes it from the session and never from the body. */
  raise: (req: {
    bookingId?: number | null
    classRegistrationId?: number | null
    clientPackageId?: number | null
    clientMembershipId?: number | null
    reason: string
  }) => {
    const body = { reason: req.reason }
    if (req.classRegistrationId) {
      return api.post<DisputeResponse>(
        `/api/class-registrations/${req.classRegistrationId}/dispute`, body)
    }
    if (req.clientPackageId) {
      return api.post<DisputeResponse>(
        `/api/client-packages/${req.clientPackageId}/dispute`, body)
    }
    if (req.clientMembershipId) {
      return api.post<DisputeResponse>(
        `/api/client-memberships/${req.clientMembershipId}/dispute`, body)
    }
    return api.post<DisputeResponse>('/api/disputes', { ...body, bookingId: req.bookingId })
  },

  /** `refundPercentage` is only meaningful alongside refundIssued — left
   *  undefined it means the whole amount, which is what this call did before
   *  partial refunds existed. */
  resolve: (disputeId: number, resolutionNotes: string, refundIssued: boolean,
            refundPercentage?: number) =>
    api.patch<DisputeResponse>(`/api/disputes/${disputeId}/resolve`, {
      resolutionNotes, refundIssued, refundPercentage,
    }),

  listOpen: () =>
    api.get<DisputeResponse[]>('/api/disputes/open'),

  redeem: (disputeId: number) =>
    api.patch<DisputeResponse>(`/api/disputes/${disputeId}/redeem`),
}