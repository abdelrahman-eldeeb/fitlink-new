/**
 * What formats a package's sessions can be taken in.
 *
 * Replaces the `isOnline` boolean, which could only say one or the other. A
 * client may hold just one active package per coach, so somebody who wanted
 * both had to choose; `BOTH` is the way out, and the server only allows it for
 * independent coaches — a gym-affiliated coach's in-person packages are placed
 * by the gym, and a package spanning both would be half the gym's.
 */
export type PackageDelivery = 'IN_PERSON' | 'ONLINE' | 'BOTH'

/** Translation key for the badge shown next to a package's name. */
export function deliveryLabelKey(mode: PackageDelivery | undefined, isOnline?: boolean): string {
  switch (resolve(mode, isOnline)) {
    case 'ONLINE': return 'deliveryMode.online'
    case 'BOTH':   return 'deliveryMode.both'
    default:       return 'deliveryMode.inPerson'
  }
}

/** Whether this package can pay for a session delivered that way. */
export function coversSession(
  mode: PackageDelivery | undefined,
  sessionIsOnline: boolean,
  isOnline?: boolean,
): boolean {
  const resolved = resolve(mode, isOnline)
  return resolved === 'BOTH' || (sessionIsOnline ? resolved === 'ONLINE' : resolved === 'IN_PERSON')
}

/** True for anything that is not strictly in-person — drives the accent colour. */
export function hasOnlineComponent(mode: PackageDelivery | undefined, isOnline?: boolean): boolean {
  return resolve(mode, isOnline) !== 'IN_PERSON'
}

/**
 * The server sends both fields; `deliveryMode` is the real one. The `isOnline`
 * fallback is here for a response written before the column existed, and it
 * cannot describe BOTH — which is why every call site should pass
 * `deliveryMode` first and let this only ever be the safety net.
 */
function resolve(mode: PackageDelivery | undefined, isOnline?: boolean): PackageDelivery {
  if (mode) return mode
  return isOnline ? 'ONLINE' : 'IN_PERSON'
}

/**
 * Whether a package can pay for a session on `slotDate` (owner rule
 * 2026-10-12, mirrored from ClientPackage.coversSessionOn on the server): not
 * on the package's expiry date or later. Compared as calendar dates — the
 * YYYY-MM-DD prefix of both — so an expiry at midnight opening a date closes
 * that whole date. No expiry (a session-count package) covers any date.
 */
export function coversSessionDate(expiresAt: string | null | undefined, slotDate: string): boolean {
  return !expiresAt || slotDate.slice(0, 10) < expiresAt.slice(0, 10)
}
