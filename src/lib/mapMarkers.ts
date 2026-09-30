/**
 * Explore's list and map are one dataset: the markers are derived from the
 * exact rows the list shows, in the same order, so a filter that removes a gym
 * from the list removes its pin too. A row without a valid location is kept
 * out of the map (and counted) rather than pinned somewhere made up.
 */
export interface MapMarker {
  id: number
  latitude: number
  longitude: number
  /** Short label for the marker's accessible name. */
  label: string
}

export function isValidPoint(lat: unknown, lng: unknown): boolean {
  return typeof lat === 'number' && typeof lng === 'number'
    && Number.isFinite(lat) && Number.isFinite(lng)
    && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180
}

export function toMarkers<T extends { id: number; latitude?: number | null; longitude?: number | null }>(
  rows: T[],
  label: (row: T) => string,
): { markers: MapMarker[]; unlocated: number } {
  const markers: MapMarker[] = []
  let unlocated = 0
  for (const row of rows) {
    if (isValidPoint(row.latitude, row.longitude)) {
      markers.push({ id: row.id, latitude: row.latitude as number, longitude: row.longitude as number, label: label(row) })
    } else {
      unlocated++
    }
  }
  return { markers, unlocated }
}

/** Identity of a result set — the map re-frames when this changes, and only
 *  then, so it never snaps back while the client is panning around. */
export function markersKey(markers: MapMarker[]): string {
  return markers.map(m => m.id).join(',')
}
