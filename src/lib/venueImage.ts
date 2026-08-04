/**
 * Where a venue or coach card gets its picture.
 *
 * The layout is photo-led, but the data often has no photo: a gym only has a
 * cover once its manager uploads one, and coaches have none at all. So this
 * resolves down a chain rather than assuming:
 *
 *   1. the record's own image (a gym cover)
 *   2. a deterministic brand gradient carrying the venue's initial
 *
 * Step 2 is not a placeholder waiting to be replaced — it is the real treatment
 * for anything without its own photograph. It keeps every card filled and
 * on-brand without a library of stock imagery to source, licence and ship.
 */

/* Teal-led gradient pairs, so a card with no photo still reads as ours rather
   than as a hole in the layout. */
const GRADIENTS = [
  'linear-gradient(135deg, #00575A 0%, #00ACB3 100%)',
  'linear-gradient(135deg, #0F172A 0%, #007378 100%)',
  'linear-gradient(135deg, #005558 0%, #26D5E4 100%)',
  'linear-gradient(135deg, #334155 0%, #009099 100%)',
  'linear-gradient(135deg, #0F172A 0%, #00C4CC 100%)',
]

/** Stable per name, so a given gym or coach keeps the same gradient between visits. */
export function fallbackGradient(seed: string): string {
  let hash = 0
  for (let i = 0; i < seed.length; i++) hash = (hash * 31 + seed.charCodeAt(i)) | 0
  return GRADIENTS[Math.abs(hash) % GRADIENTS.length]
}

export interface VenueImage {
  /** Undefined means "no photo" — render the gradient instead. */
  src?: string
  gradient: string
  /** First letter, drawn on the gradient so an imageless card still identifies. */
  initial: string
}

export function venueImage(name: string, ownImage: string | null | undefined): VenueImage {
  return {
    src: ownImage ?? undefined,
    gradient: fallbackGradient(name),
    initial: name.trim().charAt(0).toUpperCase() || '?',
  }
}
