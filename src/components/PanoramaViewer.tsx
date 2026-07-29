import { useEffect, useRef } from 'react'
import { Viewer } from '@photo-sphere-viewer/core'
import '@photo-sphere-viewer/core/index.css'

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

/** US-28a/US-28b — renders a single 360° equirectangular panorama (base64
 *  data URL or plain URL). Re-mounts the viewer whenever the image changes. */
export function PanoramaViewer({ panorama, className }: { panorama: string; className?: string }) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!containerRef.current) return
    const { url, revoke } = toObjectUrl(panorama)
    const viewer = new Viewer({
      container: containerRef.current,
      panorama: url,
      navbar: ['zoom', 'fullscreen'],
      defaultZoomLvl: 0,
    })
    return () => { viewer.destroy(); revoke() }
  }, [panorama])

  return <div ref={containerRef} className={className ?? 'w-full h-72 rounded-card overflow-hidden'} />
}
