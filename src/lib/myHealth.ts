import type { CoachHealthResponse, MyHealthResponse } from '../types'

/**
 * Which My Health screen to show (phase_cg), decided in one pure place so
 * every state is tested (tests/health/myHealth.test.ts) and the screen never
 * guesses. The server's status is the source; this only maps it.
 *
 * Stored data is shown whenever there is some — also while a reconnect is
 * needed or the last sync failed — with the problem stated above it. WHOOP
 * being down never empties the screen.
 */
export type ClientHealthView =
  | { kind: 'loading' }
  | { kind: 'error' }                      // FitLink could not load My Health
  | { kind: 'unavailable' }                // this server has no WHOOP yet
  | { kind: 'notConnected' }
  | { kind: 'syncing' }                    // connected, first import not finished
  | { kind: 'noData' }
  | { kind: 'data'; stale: boolean; problem: HealthProblem | null }
  | { kind: 'problem'; problem: HealthProblem }   // a problem and nothing stored

export type HealthProblem = 'expired' | 'revoked' | 'apiError'

export function clientHealthView(res: MyHealthResponse | null, loading: boolean, failed: boolean): ClientHealthView {
  if (loading && !res) return { kind: 'loading' }
  if (failed || !res) return { kind: 'error' }
  if (res.status === 'NOT_CONNECTED') return res.available ? { kind: 'notConnected' } : { kind: 'unavailable' }
  const problem: HealthProblem | null =
    res.status === 'TOKEN_EXPIRED' ? 'expired'
    : res.status === 'REVOKED' ? 'revoked'
    : res.status === 'API_ERROR' ? 'apiError' : null
  if (res.snapshot) return { kind: 'data', stale: res.snapshot.stale, problem }
  if (problem) return { kind: 'problem', problem }
  if (res.status === 'SYNCING' || res.status === 'CONNECTED') return { kind: 'syncing' }
  return { kind: 'noData' }
}

export type CoachHealthView =
  | { kind: 'loading' }
  | { kind: 'error' }
  /** The server said 404: no session ahead and no live package with this coach. */
  | { kind: 'notPermitted' }
  | { kind: 'notAvailable' }
  | { kind: 'noData' }
  | { kind: 'data'; stale: boolean }

export function coachHealthView(res: CoachHealthResponse | null, loading: boolean,
                                notPermitted: boolean, failed: boolean): CoachHealthView {
  if (loading && !res) return { kind: 'loading' }
  if (notPermitted) return { kind: 'notPermitted' }
  if (failed || !res) return { kind: 'error' }
  if (res.status === 'NOT_AVAILABLE') return { kind: 'notAvailable' }
  if (!res.snapshot) return { kind: 'noData' }
  return { kind: 'data', stale: res.snapshot.stale }
}

// ── numbers, as WHOOP measures them — rounded, never invented ──────────────

/** Sleep as hours and minutes. */
export function sleepParts(ms: number): { h: number; m: number } {
  const totalMinutes = Math.round(ms / 60_000)
  return { h: Math.floor(totalMinutes / 60), m: totalMinutes % 60 }
}

/** WHOOP strain runs 0–21, shown to one decimal. */
export function strain(value: number): string {
  return value.toFixed(1)
}

export function whole(value: number): string {
  return String(Math.round(value))
}
