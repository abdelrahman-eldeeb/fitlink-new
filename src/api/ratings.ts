import { api } from './client'
import type {
  CoachRatingResponse, GymRatingResponse, PackageRatingResponse,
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

  markClassAttended: (classScheduleId: number, clientProfileId: number) =>
    api.patch<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}/attend`),
}
