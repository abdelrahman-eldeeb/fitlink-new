import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type * as Leaflet from 'leaflet'
import { loadLeaflet, pinIcon, TILE_URL, TILE_ATTRIBUTION, DEFAULT_CENTER, DEFAULT_ZOOM } from './leaflet'

export type Pin = [number, number]

/**
 * A map with one draggable pin — tap to drop it, drag or tap again to move it.
 * Controlled: it shows `value` and reports changes; saving is the caller's
 * business (the profile saves on its own button, sign-up sends it with the
 * form). Never reads this device's GPS: whoever is filling it in may be
 * anywhere, and a provider's location is where they train.
 */
export function PinMap({ value, onChange, className = 'h-[260px]', readOnly = false }: {
  value: Pin | null
  onChange?: (pin: Pin) => void
  className?: string
  /** Shows a pin someone else owns (a coach's gym on sign-up): no tapping,
   *  no dragging, and the view follows the pin when it changes. */
  readOnly?: boolean
}) {
  const { t } = useTranslation()
  const el = useRef<HTMLDivElement>(null)
  const L = useRef<typeof Leaflet | null>(null)
  const map = useRef<Leaflet.Map | null>(null)
  const marker = useRef<Leaflet.Marker | null>(null)
  const onChangeRef = useRef(onChange)
  onChangeRef.current = onChange
  const [ready, setReady] = useState(false)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let cancelled = false
    let resize: ResizeObserver | null = null
    loadLeaflet()
      .then(leaflet => {
        if (cancelled || !el.current) return
        L.current = leaflet
        const m = leaflet.map(el.current).setView(value ?? DEFAULT_CENTER, value ? 16 : DEFAULT_ZOOM)
        leaflet.tileLayer(TILE_URL, { maxZoom: 19, attribution: TILE_ATTRIBUTION }).addTo(m)
        if (!readOnly) {
          m.on('click', (e: Leaflet.LeafletMouseEvent) => onChangeRef.current?.([round6(e.latlng.lat), round6(e.latlng.lng)]))
        }
        map.current = m
        // The form or section can still be laying out around the map.
        resize = new ResizeObserver(() => m.invalidateSize())
        resize.observe(el.current)
        setReady(true)
      })
      .catch(() => { if (!cancelled) setFailed(true) })
    return () => {
      cancelled = true
      resize?.disconnect()
      map.current?.remove()
      map.current = null
      marker.current = null
    }
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  // Keep the one marker in step with `value`.
  useEffect(() => {
    const leaflet = L.current
    const m = map.current
    if (!ready || !leaflet || !m) return
    if (!value) { marker.current?.remove(); marker.current = null; return }
    // Nobody taps a read-only map, so a new pin would otherwise be off screen.
    // Un-animated: a view change mid-animation is dropped.
    if (readOnly) m.setView(value, 16, { animate: false })
    if (marker.current) { marker.current.setLatLng(value); return }
    marker.current = leaflet.marker(value, { draggable: !readOnly, icon: pinIcon(leaflet, true, t('location.pinLabel')) })
      .on('dragend', () => {
        const ll = marker.current!.getLatLng()
        onChangeRef.current?.([round6(ll.lat), round6(ll.lng)])
      })
      .addTo(m)
  }, [ready, value?.[0], value?.[1]]) // eslint-disable-line react-hooks/exhaustive-deps

  if (failed) {
    return (
      <div className={`${className} rounded-card bg-ink-100 flex items-center justify-center px-6 text-center`}>
        <p className="text-sm text-ink-500">{t('map.unavailable')}</p>
      </div>
    )
  }
  return (
    // Leaflet lays out its controls for LTR; the page around it may be RTL.
    <div dir="ltr" className={`${className} relative rounded-card overflow-hidden bg-ink-100 isolate`}>
      <div ref={el} className="absolute inset-0" role="region" aria-label={t('location.mapLabel')} />
    </div>
  )
}

/** Six decimals is ~10 cm — more than a tap can mean. */
function round6(n: number) {
  return Math.round(n * 1e6) / 1e6
}
