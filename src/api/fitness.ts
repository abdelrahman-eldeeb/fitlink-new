import { api } from './client'
import type { FitnessActivityResponse, FitnessConnectionResponse, ConnectStartResponse } from '../types'

/**
 * Strava, and whatever else ever reports workouts.
 *
 * No call here passes a userId. Every endpoint takes it as an optional query
 * parameter and falls back to the session's own user — which is the only
 * value the server will accept anyway, since `requireOwnUserId` pins it. Not
 * sending it is both shorter and impossible to get wrong.
 *
 * There are no tokens in any of these shapes. The provider's access and
 * refresh tokens live encrypted on the server and never cross this boundary;
 * `ConnectionResponse` has no field for one, so no change here can start
 * carrying it by accident.
 */
export const fitnessApi = {
  /** Every provider and its status, connected or not, in one call. */
  listConnections: () =>
    api.get<FitnessConnectionResponse[]>('/api/fitness/connections'),

  /**
   * Returns the provider's consent URL rather than redirecting, so the app
   * decides how to navigate. The browser comes back to the callback endpoint,
   * which redirects to My Progress with a status flag.
   */
  startConnect: (provider: string) =>
    api.post<ConnectStartResponse>(`/api/fitness/${provider}/connect`, {}),

  disconnect: (provider: string) =>
    api.delete<void>(`/api/fitness/${provider}`),

  /**
   * Recorded workouts, newest first. Fetched from the provider on every call —
   * nothing is stored server-side — so this is rate-limited and the screen
   * loads it once rather than on every focus.
   */
  listActivities: (provider: string, days?: number) =>
    api.get<FitnessActivityResponse[]>(
      `/api/fitness/${provider}/activities${days ? `?days=${days}` : ''}`),
}
