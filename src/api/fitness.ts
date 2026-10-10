import { api } from './client'
import type {
  CoachHealthResponse, ConnectStartResponse, FitnessConnectionResponse, MyHealthResponse, RunDetail, RunPage,
  RunPeriod, RunRange, RunStats, StravaSyncResponse,
} from '../types'

/**
 * Strava and My Runs.
 *
 * No call here passes a userId. Every endpoint takes it as an optional query
 * parameter and falls back to the session's own user — which is the only
 * value the server will accept anyway, since `requireOwnUserId` pins it. Not
 * sending it is both shorter and impossible to get wrong.
 *
 * There are no tokens in any of these shapes. The provider's access and
 * refresh tokens live encrypted on the server and never cross this boundary.
 *
 * Runs are read from FitLink's own copy (phase_cf), never from Strava, so they
 * load with Strava disconnected or down.
 */
export const fitnessApi = {
  /** Every provider and its status, connected or not, in one call. */
  listConnections: () =>
    api.get<FitnessConnectionResponse[]>('/api/fitness/connections'),

  /**
   * Returns the provider's consent URL rather than redirecting, so the app
   * decides how to navigate. The browser comes back to the callback endpoint,
   * which imports the runs and redirects to My Progress with a status flag.
   */
  startConnect: (provider: string) =>
    api.post<ConnectStartResponse>(`/api/fitness/${provider}/connect`, {}),

  /**
   * Finishes a connect after Strava's consent: the callback hands `code` and
   * `state` back to the app, and the signed-in app sends them here. Refused
   * unless this account started the connect. Runs the first import.
   */
  completeConnect: (provider: string, code: string, state: string) =>
    api.post<{ status: 'connected' | 'taken' | 'failed' }>(`/api/fitness/${provider}/complete`, { code, state }),

  disconnect: (provider: string) =>
    api.delete<void>(`/api/fitness/${provider}`),

  /** "Sync now": the server imports from Strava and stores the runs. */
  syncStrava: () =>
    api.post<StravaSyncResponse>('/api/fitness/strava/sync', {}),

  listRuns: (range: RunRange, page = 0, size = 20) =>
    api.get<RunPage>(`/api/fitness/runs?range=${range}&page=${page}&size=${size}`),

  getRun: (runId: number) =>
    api.get<RunDetail>(`/api/fitness/runs/${runId}`),

  runStats: (range: RunRange) =>
    api.get<RunStats>(`/api/fitness/runs/stats?range=${range}`),

  runsWeekly: (weeks = 8) =>
    api.get<RunPeriod[]>(`/api/fitness/runs/weekly?weeks=${weeks}`),

  runsMonthly: (months = 12) =>
    api.get<RunPeriod[]>(`/api/fitness/runs/monthly?months=${months}`),

  /**
   * My Health (phase_cg): the signed-in client's own, from FitLink's stored
   * copy — it loads with WHOOP disconnected or down. Connect, complete and
   * disconnect are the shared calls above with provider 'whoop'.
   */
  myHealth: () =>
    api.get<MyHealthResponse>('/api/fitness/health'),

  /** The client's "share My Health with my coaches" switch (off by default). */
  setHealthSharing: (shareWithCoaches: boolean) =>
    api.put<MyHealthResponse>('/api/fitness/health/sharing', { shareWithCoaches }),

  /** "Refresh": the server imports from WHOOP now (rate-limited). */
  syncWhoop: () =>
    api.post<MyHealthResponse>('/api/fitness/whoop/sync', {}),

  /**
   * A client's My Health for their coach. The server decides: a session still
   * ahead or a live package with this coach, and the client's sharing switch
   * on. Anyone else gets 404.
   */
  clientHealth: (clientProfileId: number) =>
    api.get<CoachHealthResponse>(`/api/clients/${clientProfileId}/health/wearable`),

  /**
   * DEV_ONLY — drives the server's mock WHOOP (shown when My Health says
   * `mock`), so every state can be seen without a WHOOP account.
   */
  mockWhoop: {
    revoke: () => api.post<unknown>('/api/fitness/whoop/mock/revoke', {}),
    expire: () => api.post<unknown>('/api/fitness/whoop/mock/expire', {}),
    fail: () => api.post<unknown>('/api/fitness/whoop/mock/fail', {}),
    empty: (on: boolean) => api.post<unknown>(`/api/fitness/whoop/mock/empty?on=${on}`, {}),
    addWorkout: () => api.post<unknown>('/api/fitness/whoop/mock/workouts', {}),
  },

  /**
   * Development only — the server's mock Strava (shown when the connection
   * says `mock`). Each changes the mock data and delivers the webhook Strava
   * would send, through the real webhook path.
   */
  mockStrava: {
    createRun: () => api.post<unknown>('/api/fitness/strava/mock/activities', {}),
    editRun: (activityId: string) => api.patch<unknown>(`/api/fitness/strava/mock/activities/${activityId}`, {}),
    deleteRun: (activityId: string) => api.delete<unknown>(`/api/fitness/strava/mock/activities/${activityId}`),
    activities: () => api.get<{ providerActivityId: string; name: string; type: string; startedAt: string }[]>(
      '/api/fitness/strava/mock/activities'),
    revoke: () => api.post<unknown>('/api/fitness/strava/mock/revoke', {}),
  },
}
