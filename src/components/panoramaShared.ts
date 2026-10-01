/** Shared by the tour viewer and the admin's panorama editor. */

/**
 * Base64 data URLs (areas uploaded before R2) are converted to a fresh blob:
 * URL per mount rather than passed straight through. React 18 StrictMode's
 * dev-mode double-invoke destroys the first viewer mid-fetch; if the second
 * re-requests the *same* data: URI, the browser treats it as the same
 * (aborted) request and it never resolves. R2 URLs pass through untouched.
 */
export function toObjectUrl(dataUrl: string): { url: string; revoke: () => void } {
  const match = dataUrl.match(/^data:([^;]+);base64,(.*)$/s)
  if (!match) return { url: dataUrl, revoke: () => {} }
  const [, mime, base64] = match
  const bytes = atob(base64)
  const arr = new Uint8Array(bytes.length)
  for (let i = 0; i < bytes.length; i++) arr[i] = bytes.charCodeAt(i)
  const url = URL.createObjectURL(new Blob([arr], { type: mime }))
  return { url, revoke: () => URL.revokeObjectURL(url) }
}

// Street-View-style "walk this way" chevrons: a pair of stacked open chevrons
// floating where the admin placed them, rather than an app-styled badge.
const CHEVRON = '<svg width="34" height="20" viewBox="0 0 34 20" xmlns="http://www.w3.org/2000/svg">'
  + '<path d="M3 17 L17 3 L31 17" stroke="currentColor" stroke-width="4.5" fill="none" '
  + 'stroke-linecap="round" stroke-linejoin="round"/></svg>'

/**
 * One navigation hotspot. The label is admin-written text, so it goes in with
 * textContent — never as HTML.
 */
export function hotspotElement(label: string, opts: { selected?: boolean; pending?: boolean } = {}): HTMLElement {
  const root = document.createElement('div')
  root.style.cssText = 'display:flex;flex-direction:column;align-items:center;cursor:pointer;'
    + 'filter:drop-shadow(0 1px 3px rgba(0,0,0,0.75));'
    + `color:${opts.selected ? '#00C4CC' : '#ffffff'};${opts.pending ? 'opacity:0.75;' : ''}`
  const top = document.createElement('div')
  top.innerHTML = CHEVRON
  const bottom = document.createElement('div')
  bottom.style.marginTop = '-9px'
  bottom.innerHTML = CHEVRON
  root.append(top, bottom)
  if (label) {
    const text = document.createElement('span')
    text.textContent = label
    text.style.cssText = 'color:#fff;font-size:11px;font-weight:600;margin-top:2px;max-width:140px;'
      + 'overflow:hidden;text-overflow:ellipsis;white-space:nowrap;text-shadow:0 1px 3px rgba(0,0,0,0.85)'
    root.append(text)
  }
  return root
}
