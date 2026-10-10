import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { loadLeaflet, TILE_URL, TILE_ATTRIBUTION } from './leaflet'

/**
 * A run's route on the same Leaflet + OpenStreetMap setup as the rest of the
 * app (no second map provider). Read-only: the line, a start dot and a finish
 * dot, framed to fit. Leaflet loads on first use, and a failed load costs a
 * "Map unavailable" line, not the screen.
 */
export function RouteMap({ points, className = 'h-[220px]' }: {
  points: [number, number][]
  className?: string
}) {
  const { t } = useTranslation()
  const el = useRef<HTMLDivElement>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let cancelled = false
    let remove: (() => void) | null = null
    loadLeaflet()
      .then(L => {
        if (cancelled || !el.current || points.length < 2) return
        const m = L.map(el.current, { zoomControl: false, attributionControl: true })
        L.tileLayer(TILE_URL, { maxZoom: 19, attribution: TILE_ATTRIBUTION }).addTo(m)
        const line = L.polyline(points, { color: '#00C4CC', weight: 4, opacity: 0.95 }).addTo(m)
        const dot = (at: [number, number], fill: string) =>
          L.circleMarker(at, { radius: 6, color: '#ffffff', weight: 2, fillColor: fill, fillOpacity: 1 }).addTo(m)
        dot(points[0], '#007378')
        dot(points[points.length - 1], '#00C4CC')
        m.fitBounds(line.getBounds(), { padding: [20, 20] })
        const resize = new ResizeObserver(() => m.invalidateSize())
        resize.observe(el.current)
        remove = () => { resize.disconnect(); m.remove() }
      })
      .catch(() => { if (!cancelled) setFailed(true) })
    return () => { cancelled = true; remove?.() }
  }, [points])

  if (failed) return <p className="text-sm text-ink-500 py-6 text-center">{t('client.runs.mapUnavailable')}</p>
  return <div ref={el} className={`${className} w-full rounded-card overflow-hidden bg-ink-100`}
    role="img" aria-label={t('client.runs.routeLabel')} />
}
