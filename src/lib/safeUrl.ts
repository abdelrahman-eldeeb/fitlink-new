/**
 * A stored link that is safe to put in an `href`, or null.
 *
 * React 18 renders `href={value}` verbatim, `javascript:` included, and the
 * session token lives in localStorage on this origin — so a link an account
 * typed (a gym's Google Maps URL, from the public gym sign-up) must not reach
 * an anchor unchecked (security audit 2026-10-22, SA-08). The backend now
 * refuses anything but https Google Maps links; this is the screen's half,
 * which also covers rows saved before that check existed.
 */
export function safeExternalUrl(value: string | null | undefined): string | null {
  if (!value) return null
  try {
    const url = new URL(value.trim())
    return url.protocol === 'https:' ? url.href : null
  } catch {
    return null
  }
}
