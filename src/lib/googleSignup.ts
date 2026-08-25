import type { GoogleProfile } from '../types'

/**
 * Holds the verified Google identity between "sign in said you need to
 * register" and the registration form that finishes the job.
 *
 * DELIBERATELY IN MEMORY, not localStorage or sessionStorage. The ID
 * token is a bearer credential; keeping it in module state means it
 * lives only for this tab's current page session and never touches disk.
 * The cost is that a hard refresh mid-signup loses it — handled by
 * sending the user back to sign in with Google again, which is a few
 * seconds, rather than by persisting a credential we don't have to.
 */
type PendingGoogleSignup = {
  idToken: string
  profile: GoogleProfile
}

let pending: PendingGoogleSignup | null = null

export function setPendingGoogleSignup(value: PendingGoogleSignup): void {
  pending = value
}

export function getPendingGoogleSignup(): PendingGoogleSignup | null {
  return pending
}

/** Call once registration has succeeded, or when the user abandons it. */
export function clearPendingGoogleSignup(): void {
  pending = null
}
