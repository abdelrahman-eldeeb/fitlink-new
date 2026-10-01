import { useEffect, useRef } from 'react'
import { Viewer } from '@photo-sphere-viewer/core'
import { MarkersPlugin } from '@photo-sphere-viewer/markers-plugin'
import '@photo-sphere-viewer/core/index.css'
import '@photo-sphere-viewer/markers-plugin/index.css'
import { hotspotElement, toObjectUrl } from './panoramaShared'

export interface PanoramaHotspot {
  id: number
  yaw: number
  pitch: number
  label: string
}

export interface PanoramaHandle {
  /** Where the camera is looking right now. */
  getPosition: () => { yaw: number; pitch: number }
}

/**
 * One 360° panorama with its hotspots drawn where they were placed — the
 * admin's tour editor (phase_cb). Hotspots are shown, selected and placed
 * here; walking the tour is TourViewer's job.
 *
 * While `picking` is on, a click or tap on the panorama reports its yaw/pitch
 * through `onPick` instead of doing nothing, so an arrow is placed by pointing
 * at the doorway rather than by typing angles. `pending` draws where the new
 * arrow will go before it is saved.
 */
export function PanoramaViewer({
  panorama, initialView, hotspots = [], selectedId, pending, picking, onPick, onSelect, onReady, className,
}: {
  panorama: string
  initialView?: { yaw: number; pitch: number }
  hotspots?: PanoramaHotspot[]
  selectedId?: number | null
  pending?: { yaw: number; pitch: number } | null
  picking?: boolean
  onPick?: (position: { yaw: number; pitch: number }) => void
  onSelect?: (hotspotId: number) => void
  onReady?: (handle: PanoramaHandle) => void
  className?: string
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  const viewerRef = useRef<Viewer | null>(null)
  const pickingRef = useRef(picking)
  const onPickRef = useRef(onPick)
  const onSelectRef = useRef(onSelect)
  const onReadyRef = useRef(onReady)
  pickingRef.current = picking
  onPickRef.current = onPick
  onSelectRef.current = onSelect
  onReadyRef.current = onReady
  const initialViewRef = useRef(initialView)
  initialViewRef.current = initialView

  // One viewer per panorama image.
  useEffect(() => {
    if (!containerRef.current) return
    const { url, revoke } = toObjectUrl(panorama)
    const viewer = new Viewer({
      container: containerRef.current,
      panorama: url,
      navbar: ['zoom', 'fullscreen'],
      defaultZoomLvl: 0,
      defaultYaw: initialViewRef.current?.yaw ?? 0,
      defaultPitch: initialViewRef.current?.pitch ?? 0,
      touchmoveTwoFingers: false,
      mousewheelCtrlKey: false,
      plugins: [MarkersPlugin],
    })
    viewerRef.current = viewer

    viewer.addEventListener('click', ({ data }) => {
      if (!pickingRef.current || data.rightclick) return
      // A tap on an existing arrow selects it (below), it does not place a new one.
      if ((data.target as HTMLElement | undefined)?.closest?.('.psv-marker')) return
      onPickRef.current?.({ yaw: data.yaw, pitch: data.pitch })
    })
    const markers = viewer.getPlugin(MarkersPlugin) as MarkersPlugin
    markers.addEventListener('select-marker', ({ marker }) => {
      if (marker.id === 'pending') return
      onSelectRef.current?.(Number(marker.id))
    })
    onReadyRef.current?.({
      getPosition: () => {
        const p = viewer.getPosition()
        return { yaw: p.yaw, pitch: p.pitch }
      },
    })

    return () => {
      viewerRef.current = null
      viewer.destroy()
      revoke()
    }
  }, [panorama])

  // Markers redrawn in place: selecting or moving one does not reload the image.
  useEffect(() => {
    const viewer = viewerRef.current
    if (!viewer) return
    const markers = viewer.getPlugin(MarkersPlugin) as MarkersPlugin
    const list = hotspots.map(h => ({
      id: String(h.id),
      position: { yaw: h.yaw, pitch: h.pitch },
      element: hotspotElement(h.label, { selected: h.id === selectedId }),
      anchor: 'center center' as const,
    }))
    if (pending) {
      list.push({
        id: 'pending',
        position: pending,
        element: hotspotElement('', { selected: true, pending: true }),
        anchor: 'center center' as const,
      })
    }
    markers.setMarkers(list)
  }, [panorama, hotspots, selectedId, pending])

  return (
    <div ref={containerRef}
      className={(className ?? 'w-full h-80 rounded-card overflow-hidden') + ' isolate' + (picking ? ' cursor-crosshair' : '')} />
  )
}
