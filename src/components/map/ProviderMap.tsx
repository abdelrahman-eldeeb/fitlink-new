import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { LocateFixed } from 'lucide-react'
import type * as Leaflet from 'leaflet'
import { loadLeaflet, pinIcon, TILE_URL, TILE_ATTRIBUTION, DEFAULT_CENTER, DEFAULT_ZOOM } from './leaflet'
import { markersKey, type MapMarker } from '../../lib/mapMarkers'

/**
 * The one map behind Explore's Gyms and Coaches tabs. It draws what it is
 * given — the same rows as the list beside it (see lib/mapMarkers) — and the
 * client's own position as a distinct blue dot. It fetches nothing and knows
 * nothing about gyms or coaches; the page decides what a marker opens.
 *
 * Framing: the view fits the markers (and the client) when the result set
 * changes, and not otherwise — a client panning around is never snapped back
 * because their position refreshed. The locate button re-frames on demand.
 */
export function ProviderMap({
  markers,
  me,
  selectedId,
  onSelect,
  className = 'h-[360px]',
}: {
  markers: MapMarker[]
  me: { latitude: number; longitude: number; accuracy: number | null } | null
  selectedId: number | null
  onSelect: (id: number | null) => void
  className?: string
}) {
  const { t } = useTranslation()
  const el = useRef<HTMLDivElement>(null)
  const L = useRef<typeof Leaflet | null>(null)
  const map = useRef<Leaflet.Map | null>(null)
  const pins = useRef<Leaflet.LayerGroup | null>(null)
  const meLayer = useRef<Leaflet.LayerGroup | null>(null)
  const framedKey = useRef<string | null>(null)
  const onSelectRef = useRef(onSelect)
  onSelectRef.current = onSelect
  const [ready, setReady] = useState(false)
  const [failed, setFailed] = useState(false)

  // Create once; tear down on unmount (no leaked map, listeners or tiles).
  useEffect(() => {
    let cancelled = false
    let resize: ResizeObserver | null = null
    loadLeaflet()
      .then(leaflet => {
        if (cancelled || !el.current) return
        L.current = leaflet
        const m = leaflet.map(el.current, { zoomControl: true, attributionControl: true })
          .setView(DEFAULT_CENTER, DEFAULT_ZOOM)
        leaflet.tileLayer(TILE_URL, { maxZoom: 19, attribution: TILE_ATTRIBUTION }).addTo(m)
        pins.current = leaflet.layerGroup().addTo(m)
        meLayer.current = leaflet.layerGroup().addTo(m)
        m.on('click', () => onSelectRef.current(null))
        map.current = m
        // Leaflet measures its box once; the page can still be laying out
        // (fonts, the list above it). Re-measure whenever the box changes.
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
    }
  }, [])

  // Provider pins — redrawn whenever the list's rows or the selection change.
  useEffect(() => {
    const leaflet = L.current
    if (!ready || !leaflet || !pins.current) return
    pins.current.clearLayers()
    for (const m of markers) {
      const selected = m.id === selectedId
      leaflet.marker([m.latitude, m.longitude], {
        icon: pinIcon(leaflet, selected, m.label),
        title: m.label,
        keyboard: true,
        zIndexOffset: selected ? 1000 : 0,
      })
        .on('click', e => { leaflet.DomEvent.stopPropagation(e); onSelectRef.current(m.id) })
        .on('keypress', () => onSelectRef.current(m.id))
        .addTo(pins.current)
    }
  }, [ready, markers, selectedId])

  // The client's own position: a blue dot and its accuracy ring, drawn apart
  // from every provider pin. Shown only on this client's screen.
  useEffect(() => {
    const leaflet = L.current
    if (!ready || !leaflet || !meLayer.current) return
    meLayer.current.clearLayers()
    if (!me) return
    if (me.accuracy != null && me.accuracy < 3000) {
      leaflet.circle([me.latitude, me.longitude], {
        radius: me.accuracy, stroke: false, fillColor: '#2563eb', fillOpacity: 0.12, interactive: false,
      }).addTo(meLayer.current)
    }
    leaflet.circleMarker([me.latitude, me.longitude], {
      radius: 7, color: '#fff', weight: 3, fillColor: '#2563eb', fillOpacity: 1, interactive: false,
    }).addTo(meLayer.current)
  }, [ready, me?.latitude, me?.longitude, me?.accuracy])

  /* `animate` is off for the automatic re-frame: the client's dot and the
     results arrive a render apart, and Leaflet silently drops a view change
     made while a zoom animation is still running — the second, complete
     framing was lost. The client's own recenter tap keeps the animation. */
  function frame(animate: boolean) {
    const leaflet = L.current
    const m = map.current
    if (!leaflet || !m) return
    m.invalidateSize()
    const points: [number, number][] = markers.map(p => [p.latitude, p.longitude])
    if (me) points.push([me.latitude, me.longitude])
    if (points.length === 0) m.setView(DEFAULT_CENTER, DEFAULT_ZOOM, { animate })
    else if (points.length === 1) m.setView(points[0], 14, { animate })
    // maxZoom keeps two gyms on one street from filling the screen.
    else m.fitBounds(leaflet.latLngBounds(points), { padding: [36, 36], maxZoom: 15, animate })
  }

  // Re-frame when the result set changes (a filter, a new search, the first
  // position arriving) — never on a mere position refresh or a pan.
  const key = markersKey(markers) + (me ? '|me' : '')
  useEffect(() => {
    if (!ready || framedKey.current === key) return
    framedKey.current = key
    frame(false)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, key])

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
      <div ref={el} className="absolute inset-0" aria-label={t('map.label')} role="region" />
      {ready && (
        <button
          type="button"
          onClick={() => frame(true)}
          aria-label={t('map.recenter')}
          className="absolute bottom-3 end-3 z-[500] w-10 h-10 rounded-full bg-surface shadow-card
                     flex items-center justify-center text-brand"
        >
          <LocateFixed className="w-5 h-5" />
        </button>
      )}
    </div>
  )
}
