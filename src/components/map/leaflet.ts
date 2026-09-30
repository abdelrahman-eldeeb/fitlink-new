import type * as Leaflet from 'leaflet'

/**
 * Leaflet, loaded on first use: a client who never opens a map never
 * downloads it, and a failed download costs a "Map unavailable" note, not the
 * screen around it.
 */
let loading: Promise<typeof Leaflet> | null = null

export function loadLeaflet(): Promise<typeof Leaflet> {
  if (!loading) {
    loading = Promise.all([import('leaflet'), import('leaflet/dist/leaflet.css')])
      .then(([mod]) => (mod as unknown as { default?: typeof Leaflet }).default ?? (mod as unknown as typeof Leaflet))
      .catch(err => { loading = null; throw err })
  }
  return loading
}

/** OpenStreetMap's standard tiles. Their attribution is a licence
 *  requirement, not decoration. For production traffic OSM's tile policy asks
 *  for a commercial tile provider — swap the URL here, nowhere else. */
export const TILE_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png'
export const TILE_ATTRIBUTION = '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'

/** Where a map opens when it has nothing to frame — FitLink is Alexandria-only.
 *  A view default, never stored as anyone's location. */
export const DEFAULT_CENTER: [number, number] = [31.2001, 29.9187]
export const DEFAULT_ZOOM = 12

/** Provider names are user-written and go into marker HTML. */
function escapeHtml(s: string) {
  return s.replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]!))
}

/** A round brand pin; bigger when selected. No image assets to bundle. */
export function pinIcon(L: typeof Leaflet, selected: boolean, label: string) {
  const size = selected ? 30 : 22
  return L.divIcon({
    className: '',
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
    html: `<span role="img" aria-label="${escapeHtml(label)}" style="display:block;width:${size}px;height:${size}px;border-radius:9999px;background:${selected ? '#007378' : '#00C4CC'};border:3px solid #fff;box-shadow:0 1px 4px rgba(0,0,0,.35)"></span>`,
  })
}
