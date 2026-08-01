import { useEffect, useRef } from 'react'
import { Viewer } from '@photo-sphere-viewer/core'
import { MarkersPlugin } from '@photo-sphere-viewer/markers-plugin'
import '@photo-sphere-viewer/core/index.css'
import '@photo-sphere-viewer/markers-plugin/index.css'
import type { TourDirection } from '../types'

// Base64 data URLs are converted to a fresh blob: URL per mount rather than
// passed straight through. React 18 StrictMode's dev-mode double-invoke of
// this effect destroys the first Viewer mid-fetch; if the second Viewer
// re-requests the *same* data: URI, the browser's network cache treats it as
// the same (aborted) request and it never resolves. A unique object URL per
// mount guarantees the second attempt is a genuinely fresh fetch.
function toObjectUrl(dataUrl: string): { url: string; revoke: () => void } {
  const match = dataUrl.match(/^data:([^;]+);base64,(.*)$/s)
  if (!match) return { url: dataUrl, revoke: () => {} }
  const [, mime, base64] = match
  const bytes = atob(base64)
  const arr = new Uint8Array(bytes.length)
  for (let i = 0; i < bytes.length; i++) arr[i] = bytes.charCodeAt(i)
  const url = URL.createObjectURL(new Blob([arr], { type: mime }))
  return { url, revoke: () => URL.revokeObjectURL(url) }
}

export interface PanoramaLink {
  id: number
  direction: TourDirection
  label: string
}

// Fixed cardinal mapping so "walk right" always sits to the visual right of
// wherever the viewer is currently facing when the panorama loads.
const DIRECTION_YAW: Record<TourDirection, number> = {
  FORWARD: 0,
  RIGHT: Math.PI / 2,
  BACK: Math.PI,
  LEFT: -Math.PI / 2,
}

// Street-View-style "walk this way" chevrons: a pair of stacked open
// double-chevrons floating on the ground, rather than an app-styled badge -
// this is what a real 360° tour's directional navigation looks like.
const CHEVRON_SVG = `
  <svg width="34" height="20" viewBox="0 0 34 20" xmlns="http://www.w3.org/2000/svg">
    <path d="M3 17 L17 3 L31 17" stroke="#ffffff" stroke-width="4.5"
          fill="none" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>`

function markerHtml(label: string): string {
  return `
    <div style="display:flex;flex-direction:column;align-items:center;cursor:pointer;
                filter:drop-shadow(0 1px 3px rgba(0,0,0,0.7))">
      <div>${CHEVRON_SVG}</div>
      <div style="margin-top:-9px">${CHEVRON_SVG}</div>
      <span style="color:#fff;font-size:11px;font-weight:600;margin-top:2px;
                   text-shadow:0 1px 3px rgba(0,0,0,0.85);white-space:nowrap">${label}</span>
    </div>`
}

/** US-28a/US-28b — renders a single 360° equirectangular panorama (base64
 *  data URL or plain URL). Re-mounts the viewer whenever the image changes.
 *  Optionally renders clickable directional markers (US-tour-walkthrough)
 *  so a client can "walk" straight into a linked area. */
export function PanoramaViewer({
  panorama, className, links, onNavigate,
}: {
  panorama: string
  className?: string
  links?: PanoramaLink[]
  onNavigate?: (linkId: number) => void
}) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!containerRef.current) return
    const { url, revoke } = toObjectUrl(panorama)
    const hasLinks = links != null && links.length > 0
    const viewer = new Viewer({
      container: containerRef.current,
      panorama: url,
      navbar: ['zoom', 'fullscreen'],
      defaultZoomLvl: 0,
      plugins: hasLinks
        ? [[MarkersPlugin, {
            markers: links!.map(l => ({
              id: String(l.id),
              position: { yaw: DIRECTION_YAW[l.direction], pitch: -0.35 },
              html: markerHtml(l.label),
              anchor: 'bottom center' as const,
            })),
          }]]
        : [],
    })

    if (hasLinks && onNavigate) {
      const markersPlugin = viewer.getPlugin(MarkersPlugin) as MarkersPlugin
      markersPlugin.addEventListener('select-marker', ({ marker }) => onNavigate(Number(marker.id)))
    }

    return () => { viewer.destroy(); revoke() }
  }, [panorama, links, onNavigate])

  return <div ref={containerRef} className={className ?? 'w-full h-72 rounded-card overflow-hidden'} />
}
