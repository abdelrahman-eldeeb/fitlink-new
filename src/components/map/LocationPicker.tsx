import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MapPin } from 'lucide-react'
import type * as Leaflet from 'leaflet'
import { loadLeaflet, pinIcon, TILE_URL, TILE_ATTRIBUTION, DEFAULT_CENTER, DEFAULT_ZOOM } from './leaflet'
import { Button } from '../Button'
import { useToast } from '../Toast'
import { ApiError } from '../../api/client'
import type { LocationRequest } from '../../types'

/**
 * A gym or coach setting its FIXED registered location: tap the map (or drag
 * the pin) to where it trains, then Save. This is the only way a provider's
 * location is set — deliberately not from this device's GPS, since the person
 * editing the profile may be anywhere. Clients see this pin on Explore's map
 * and get their distance to it.
 */
export function LocationPicker({
  latitude,
  longitude,
  hint,
  onSave,
}: {
  latitude: number | null | undefined
  longitude: number | null | undefined
  /** Role-specific line under the title (e.g. a gym coach's fallback). */
  hint?: string
  onSave: (req: LocationRequest) => Promise<unknown>
}) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const el = useRef<HTMLDivElement>(null)
  const L = useRef<typeof Leaflet | null>(null)
  const map = useRef<Leaflet.Map | null>(null)
  const marker = useRef<Leaflet.Marker | null>(null)
  const saved: [number, number] | null = latitude != null && longitude != null ? [latitude, longitude] : null
  const [pin, setPin] = useState<[number, number] | null>(saved)
  const [failed, setFailed] = useState(false)
  const [saving, setSaving] = useState(false)

  const dirty = (pin?.[0] ?? null) !== (saved?.[0] ?? null) || (pin?.[1] ?? null) !== (saved?.[1] ?? null)

  // A fresh profile load (after Save) resets the pin to what is stored.
  useEffect(() => { setPin(saved) }, [latitude, longitude]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    let cancelled = false
    let resize: ResizeObserver | null = null
    loadLeaflet()
      .then(leaflet => {
        if (cancelled || !el.current) return
        L.current = leaflet
        const m = leaflet.map(el.current).setView(saved ?? DEFAULT_CENTER, saved ? 16 : DEFAULT_ZOOM)
        leaflet.tileLayer(TILE_URL, { maxZoom: 19, attribution: TILE_ATTRIBUTION }).addTo(m)
        m.on('click', (e: Leaflet.LeafletMouseEvent) => setPin([round6(e.latlng.lat), round6(e.latlng.lng)]))
        map.current = m
        // The section expands around the map; re-measure as it does.
        resize = new ResizeObserver(() => m.invalidateSize())
        resize.observe(el.current)
        setPinOnMap(saved)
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

  useEffect(() => { setPinOnMap(pin) }, [pin?.[0], pin?.[1]]) // eslint-disable-line react-hooks/exhaustive-deps

  function setPinOnMap(at: [number, number] | null) {
    const leaflet = L.current
    const m = map.current
    if (!leaflet || !m) return
    if (!at) { marker.current?.remove(); marker.current = null; return }
    if (marker.current) { marker.current.setLatLng(at); return }
    marker.current = leaflet.marker(at, { draggable: true, icon: pinIcon(leaflet, true, t('location.pinLabel')) })
      .on('dragend', () => {
        const ll = marker.current!.getLatLng()
        setPin([round6(ll.lat), round6(ll.lng)])
      })
      .addTo(m)
  }

  async function save(req: LocationRequest) {
    setSaving(true)
    try {
      await onSave(req)
      showToast(t(req.latitude == null ? 'location.removed' : 'location.saved'))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('location.saveFailed'), 'error')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="space-y-3">
      <div>
        <p className="font-semibold text-ink-900 text-sm inline-flex items-center gap-1.5">
          <MapPin className="w-4 h-4 text-brand" /> {t('location.title')}
        </p>
        <p className="text-xs text-ink-500 mt-0.5">{hint ?? t('location.hint')}</p>
      </div>

      {failed ? (
        <div className="h-[260px] rounded-card bg-ink-100 flex items-center justify-center px-6 text-center">
          <p className="text-sm text-ink-500">{t('map.unavailable')}</p>
        </div>
      ) : (
        <div dir="ltr" className="h-[260px] relative rounded-card overflow-hidden bg-ink-100 isolate">
          <div ref={el} className="absolute inset-0" role="region" aria-label={t('location.mapLabel')} />
        </div>
      )}

      <p className="text-xs text-ink-500">
        {pin ? t('location.tapToMove') : t('location.tapToSet')}
      </p>

      <div className="flex gap-2">
        <Button
          className="flex-1"
          disabled={!pin || !dirty || saving}
          loading={saving}
          onClick={() => pin && save({ latitude: pin[0], longitude: pin[1] })}
        >
          {t('location.save')}
        </Button>
        {saved && (
          <Button variant="outline" disabled={saving} onClick={() => save({ latitude: null, longitude: null })}>
            {t('location.remove')}
          </Button>
        )}
      </div>
    </div>
  )
}

/** Six decimals is ~10 cm — more than a tap can mean. */
function round6(n: number) {
  return Math.round(n * 1e6) / 1e6
}
