import { api } from './client'
import type {
  CreateWorkoutPlanRequestRequest,
  RequestableSessionResponse,
  WorkoutPlanRequestResponse,
} from '../types'

/**
 * "Write me a plan for this session." Its own module rather than part of the
 * packages or bookings API because it belongs to neither: the request hangs off
 * a booking, and the packages screen is only where the client happens to start
 * it from.
 */
export const workoutRequestsApi = {
  /** The picker's feed — every online session, each with its own reason when
   *  it can't be asked about. */
  listRequestableSessions: (clientProfileId: number) =>
    api.get<RequestableSessionResponse[]>(
      `/api/clients/${clientProfileId}/workout-plan-requests/sessions`),

  listForClient: (clientProfileId: number) =>
    api.get<WorkoutPlanRequestResponse[]>(`/api/clients/${clientProfileId}/workout-plan-requests`),

  request: (clientProfileId: number, bookingId: number, req: CreateWorkoutPlanRequestRequest) =>
    api.post<WorkoutPlanRequestResponse>(
      `/api/clients/${clientProfileId}/workout-plan-requests/bookings/${bookingId}`, req),

  cancel: (clientProfileId: number, requestId: number) =>
    api.delete<void>(`/api/clients/${clientProfileId}/workout-plan-requests/${requestId}`),

  /** What the coach's bookings list badges off — one call, not one per card. */
  listPendingForCoach: (coachProfileId: number) =>
    api.get<WorkoutPlanRequestResponse[]>(`/api/coaches/${coachProfileId}/workout-plan-requests`),
}
