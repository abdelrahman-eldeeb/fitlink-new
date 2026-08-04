/**
 * Helpers for keeping a submit button grey until the form is actually
 * complete, so nobody presses a live-looking button and gets bounced by a
 * native validation bubble.
 *
 *   <Button disabled={!allFilled(fullName, email, phone, gender)} …>
 */

/** Empty means: blank/whitespace string, null, undefined, or an empty set/array. */
export function isFilled(value: unknown): boolean {
  if (value === null || value === undefined) return false
  if (typeof value === 'string') return value.trim().length > 0
  if (Array.isArray(value)) return value.length > 0
  if (value instanceof Set || value instanceof Map) return value.size > 0
  if (typeof value === 'number') return !Number.isNaN(value)
  return true
}

/** True only when every value passed is filled in. */
export function allFilled(...values: unknown[]): boolean {
  return values.every(isFilled)
}

/**
 * Scrolls a form control into view and focuses it. Used by empty states whose
 * "next step" is a form already sitting on the same page — the button points
 * at it instead of leaving the user to spot it themselves.
 */
export function focusField(id: string) {
  const field = document.getElementById(id)
  field?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  field?.focus({ preventScroll: true })
}

/**
 * Drops the empty entries of a `{ field: error }` map, so a page can build
 * errors unconditionally and still ask `hasErrors(…)` in one place.
 */
export function hasErrors(errors: Record<string, string | undefined>): boolean {
  return Object.values(errors).some(Boolean)
}
