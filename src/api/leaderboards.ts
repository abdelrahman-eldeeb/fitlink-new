import { api } from './client'

/** One place on an Explore leaderboard. Public card fields only — the server
 *  ranks, cuts to ten and sends nothing it ranked by. */
export interface LeaderboardEntry {
  rank: number
  /** Coach profile id or gym id — what the existing profile routes take. */
  id: number
  name: string
  /** Base64 data URL; absent when the coach or gym has none. */
  image?: string | null
}

export interface LeaderboardsResponse {
  /** false until the boards are switched on — show nothing at all then. */
  enabled: boolean
  coaches: LeaderboardEntry[]
  gyms: LeaderboardEntry[]
}

export const leaderboardsApi = {
  get: () => api.get<LeaderboardsResponse>('/api/explore/leaderboards'),
}
