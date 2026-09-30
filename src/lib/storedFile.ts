/**
 * A stored document or picture, in whichever form the API returns it.
 *
 * Since phase_bz files live in Cloudflare R2, so a file field is normally a
 * URL: a permanent one for public pictures, or a signed one that expires after
 * about 15 minutes for private documents (certificates, health PDFs, portfolio
 * photos). Until the one-time copy has run, a field may still hold the old
 * inline value — a data URL, or, for an old health-note PDF, bare base64.
 */

/** Something an <img>, <iframe> or <a href> can load. '' when there is nothing. */
export function fileSrc(raw: string | null | undefined): string {
  if (!raw) return ''
  if (raw.startsWith('data:') || raw.startsWith('https://') || raw.startsWith('http://')) return raw
  return `data:application/pdf;base64,${raw}`
}

/**
 * Whether to show the file as a picture rather than in a PDF viewer. A URL
 * does not say which, so the API sends `contentType`; an inline data URL says
 * it in its own prefix.
 */
export function isImageDoc(raw: string | null | undefined, contentType?: string | null): boolean {
  if (contentType) return contentType.startsWith('image/')
  return !!raw && raw.startsWith('data:image/')
}
