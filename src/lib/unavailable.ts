import type { TFunction } from 'i18next'
import { ApiError } from '../api/client'

/**
 * A suspended or unapproved coach or gym is not found — 404 — for everyone
 * but admin and the account itself, and so is every page under it: slots,
 * packages, reviews, portfolio, classes, tiers, the tour (Discoverability on
 * the server, owner 2026-09-19). Any screen that opens one by id words that
 * the same way, instead of showing the raw error.
 *
 * Null for any other failure, so the caller keeps its own message.
 */
export function unavailableMessage(err: unknown, kind: 'coach' | 'gym', t: TFunction): string | null {
  return err instanceof ApiError && err.status === 404 ? t(`client.unavailable.${kind}`) : null
}
