import { api } from './client'
import type {
  CoachRatingResponse, GymRatingResponse,
  SubmitCoachRatingRequest, SubmitGymRatingRequest,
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

  markClassAttended: (classScheduleId: number, clientProfileId: number) =>
    api.patch<void>(`/api/classes/${classScheduleId}/registrations/${clientProfileId}/attend`),
}
