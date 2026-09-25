import { ApiError } from '../api/client'

/** The shortfall the server reports when a client pays with more Tokens than
 *  they hold (409 INSUFFICIENT_TOKENS) — its own figures, never recomputed here. */
export interface TokenShortfall {
  required: number
  available: number
  missing: number
}

export function tokenShortfall(err: unknown): TokenShortfall | null {
  if (!(err instanceof ApiError) || err.status !== 409) return null
  const body = err.body as { error?: unknown; required?: unknown; available?: unknown; missing?: unknown } | null
  if (!body || typeof body !== 'object' || body.error !== 'INSUFFICIENT_TOKENS') return null
  return {
    required: Number(body.required ?? 0),
    available: Number(body.available ?? 0),
    missing: Number(body.missing ?? 0),
  }
}
