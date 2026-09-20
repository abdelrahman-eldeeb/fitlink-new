import type { ClientPackageResponse } from '../types'
import { coversSession } from './packageDelivery'

/**
 * Whether a package can be scanned for a visit right now — the client-side
 * mirror of ClientPackageService.requireScannable, so My passes never asks for
 * a pass the server will refuse and Home never points at an empty screen.
 *
 * `sessionsRemaining` already nets out sessions reserved by upcoming bookings,
 * which is the same subtraction the server makes.
 */
export function isScannablePackage(p: ClientPackageResponse): boolean {
  return p.paymentConfirmationStatus !== 'REJECTED'
    && !p.coachAssignmentPending
    && (p.expiresAt == null || new Date(p.expiresAt) > new Date())
    && (p.sessionsRemaining == null || p.sessionsRemaining > 0)
}

/**
 * Whether the client holds a package with this coach that books an in-person
 * session — the one way in person still books while the coach's gym is
 * suspended (owner, 2026-09-19: purchases made before a suspension carry on).
 * Mirrors ClientPackageService.requireValidCredit.
 */
export function holdsInPersonPackage(pkgs: ClientPackageResponse[], coachProfileId: number): boolean {
  return pkgs.some(p => p.paymentConfirmationStatus === 'CONFIRMED'
    && p.coachProfileId === coachProfileId
    && coversSession(p.deliveryMode, false, p.isOnline)
    && (p.expiresAt == null || new Date(p.expiresAt) > new Date())
    && (p.sessionsRemaining == null || p.sessionsRemaining > 0))
}
