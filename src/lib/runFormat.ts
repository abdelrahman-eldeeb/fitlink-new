/**
 * How My Runs writes its numbers. Digits only (no words), so nothing here
 * needs translating; units are added by the caller's strings.
 */

/** 5240 → "5.24" (km, two decimals). */
export function km(meters: number): string {
  return (meters / 1000).toFixed(2)
}

/** h:mm:ss, or m:ss under an hour. */
export function duration(totalSeconds: number): string {
  const s = Math.round(totalSeconds)
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const sec = s % 60
  const pad = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(sec)}` : `${m}:${pad(sec)}`
}

/** Seconds per km → "5:28". */
export function pace(secondsPerKm: number): string {
  let m = Math.floor(secondsPerKm / 60)
  let s = Math.round(secondsPerKm - m * 60)
  if (s === 60) { m += 1; s = 0 }
  return `${m}:${String(s).padStart(2, '0')}`
}

/** m/s → km/h, one decimal. */
export function kmh(metersPerSecond: number): string {
  return (metersPerSecond * 3.6).toFixed(1)
}

/** Google's encoded polyline → [lat, lng] pairs (what Strava sends). */
export function decodePolyline(encoded: string): [number, number][] {
  const points: [number, number][] = []
  let index = 0, lat = 0, lng = 0
  while (index < encoded.length) {
    for (const axis of [0, 1]) {
      let result = 0, shift = 0, b: number
      do {
        b = encoded.charCodeAt(index++) - 63
        result |= (b & 0x1f) << shift
        shift += 5
      } while (b >= 0x20 && index < encoded.length)
      const delta = result & 1 ? ~(result >> 1) : result >> 1
      if (axis === 0) lat += delta
      else lng += delta
    }
    points.push([lat / 1e5, lng / 1e5])
  }
  return points
}
