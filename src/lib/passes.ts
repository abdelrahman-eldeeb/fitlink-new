import type { ClientPackageResponse } from '../types'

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
