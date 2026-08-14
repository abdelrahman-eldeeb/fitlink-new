import { api } from './client'
import type {
  CoachRatingResponse, GymRatingResponse, MyRatingsResponse, PackageRatingResponse,
  ReviewEligibilityResponse,
  SubmitCoachRatingRequest, SubmitGymRatingRequest, SubmitPackageRatingRequest,
} from '../types'

export const ratingsApi = {
  submitCoachRating: (bookingId: number, req: SubmitCoachRatingRequest) =>
    api.post<CoachRatingResponse>(`/api/bookings/${bookingId}/rating`, req),

  listCoachRatings: (coachProfileId: number) =>
    api.get<CoachRatingResponse[]>(`/api/coaches/${coachProfileId}/ratings`),

  submitGymRating: (classRegistrationId: number, req: SubmitGymRatingRequest) =>
    api.post<GymRatingResponse>(`/api/class-registrations/${classRegistrationId}/rating`, req),

  /** A membership is a gym product, so its stars land in the gym's average
   *  alongside class ratings — same endpoint family, different source. */
  submitMembershipRating: (clientMembershipId: number, req: SubmitGymRatingRequest) =>
    api.post<GymRatingResponse>(`/api/client-memberships/${clientMembershipId}/rating`, req),

  listGymRatings: (gymId: number) =>
    api.get<GymRatingResponse[]>(`/api/gyms/${gymId}/ratings`),

  submitPackageRating: (clientPackageId: number, req: SubmitPackageRatingRequest) =>
    api.post<PackageRatingResponse>(`/api/client-packages/${clientPackageId}/rating`, req),

  listPackageRatingsForCoach: (coachProfileId: number) =>
    api.get<PackageRatingResponse[]>(`/api/coaches/${coachProfileId}/package-ratings`),

  /** Whether the client still has their one written review left for this
   *  coach and/or gym. Stars are always allowed — only the prose is capped. */
  reviewEligibility: (clientProfileId: number, opts: { coachProfileId?: number; gymId?: number }) => {
    const params = new URLSearchParams()
    if (opts.coachProfileId != null) params.set('coachProfileId', String(opts.coachProfileId))
    if (opts.gymId != null) params.set('gymId', String(opts.gymId))
    return api.get<ReviewEligibilityResponse>(
      `/api/clients/${clientProfileId}/review-eligibility?${params}`)
  },

  /** Everything this client has already rated, in one call — what the completed
   *  session/class/package/membership cards render read-only stars from. */
  myRatings: (clientProfileId: number) =>
    api.get<MyRatingsResponse>(`/api/clients/${clientProfileId}/my-ratings`),

  markClassAttended: (classScheduleId: number, clientProfileId: number) =>
    api.patch<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}/attend`),
}
