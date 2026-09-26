/**
 * Explore leaderboards: where an entry leads, and how the podium is marked.
 * Kept out of the component so the routes can be checked against the real
 * route table (tests/leaderboard).
 */
export type LeaderboardKind = 'coaches' | 'gyms'

/** The existing public profile — the same screens Explore's own cards open. */
export function leaderboardProfilePath(kind: LeaderboardKind, id: number): string {
  return kind === 'coaches' ? `/client/coach/${id}` : `/client/gym/${id}`
}

export type Podium = 'gold' | 'silver' | 'bronze'

/** #1–#3 get a medal; everyone else a plain number. */
export function podiumFor(rank: number): Podium | null {
  return rank === 1 ? 'gold' : rank === 2 ? 'silver' : rank === 3 ? 'bronze' : null
}
