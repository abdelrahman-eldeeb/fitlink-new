import { api } from './client'
import type {
  CoachRatingResponse, GymRatingResponse, PackageRatingResponse, ReviewEligibilityResponse,
  SubmitCoachRatingRequest, SubmitGymRatingRequest, SubmitPackageRatingRequest,
} from '../types'

export const ratingsApi = {
  submitCoachRating: (bookingId: number, req: SubmitCoachRatingRequest) =>
    api.post<CoachRatingResponse>(`/api/bookings/${bookingId}/rating`, req),

  listCoachRatings: (coachProfileId: number) =>
    api.get<CoachRatingResponse[]>(`/api/coaches/${coachProfileId}/ratings`),

  submitGymRating: (classRegistrationId: number, req: SubmitGymRatingRequest) =>
    api.post<GymRatingResponse>(`/api/class-registrations/${classRegistrationId}/rating`, req),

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

  markClassAttended: (classScheduleId: number, clientProfileId: number) =>
    api.patch<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}/attend`),
}
